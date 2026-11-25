/**
 * API cho nhân viên ngân hàng (web admin). Đăng nhập riêng bằng tài khoản nhân viên (bảng staff),
 * mọi thao tác thay đổi dữ liệu đều ghi nhật ký (audit_logs).
 */
const express = require('express');
const fs = require('fs');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const rateLimit = require('express-rate-limit');
const db = require('../db');
const config = require('../config');
const v = require('../utils/validate');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const push = require('../services/push');
const uploads = require('../services/uploads');
const cards = require('./cards');
const loans = require('./loans');
const chat = require('./chat');
const { money } = require('../utils/format');
const { bad, unauthorized, forbidden, notFound, conflict, locked } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();
const STAFF_TTL = '8h';
const MAX_FAILS = 5;

const loginLimiter = rateLimit({ windowMs: 15 * 60 * 1000, limit: 20, standardHeaders: true, legacyHeaders: false,
    message: { error: { code: 'TOO_MANY_REQUESTS', message: 'Đăng nhập sai quá nhiều lần, thử lại sau ít phút' } } });

function staffJson(s) {
    return { id: s.id, username: s.username, fullName: s.full_name, role: s.role, active: s.active, lastLoginAt: s.last_login_at, createdAt: s.created_at };
}

/** Ghi nhật ký thao tác của nhân viên. */
function audit(req, action, target, detail) {
    return db.query('INSERT INTO audit_logs (staff_id, staff_name, action, target, detail, ip) VALUES ($1,$2,$3,$4,$5,$6)',
        [req.staff.id, req.staff.full_name, action, target ? String(target).slice(0, 60) : null, detail ? String(detail).slice(0, 500) : null, req.ip]);
}

async function requireStaff(req, res, next) {
    try {
        const h = req.headers.authorization || '';
        const token = h.startsWith('Bearer ') ? h.slice(7) : null;
        let p = null;
        try {
            p = token && jwt.verify(token, config.jwtSecret);
        } catch (e) {
            p = null;
        }
        if (!p || p.typ !== 'staff') throw unauthorized('Phiên làm việc đã hết hạn, vui lòng đăng nhập lại');
        const r = await db.query('SELECT * FROM staff WHERE id = $1', [p.sub]);
        if (!r.rows.length || !r.rows[0].active) throw unauthorized('Tài khoản nhân viên đã bị vô hiệu hoá');
        req.staff = r.rows[0];
        next();
    } catch (e) {
        next(e);
    }
}

function requireAdmin(req, res, next) {
    if (req.staff.role !== 'admin') return next(forbidden('ADMIN_ONLY', 'Chỉ quản trị viên được thực hiện thao tác này'));
    next();
}

function page(req) {
    const limit = Math.min(Math.max(parseInt(req.query.limit, 10) || 20, 1), 100);
    const offset = Math.max((parseInt(req.query.page, 10) || 1) - 1, 0) * limit;
    return { limit, offset };
}

function dateOnly(d) {
    if (!d) return null;
    if (typeof d === 'string') return d.slice(0, 10);
    return new Date(d.getTime() + 7 * 3600 * 1000).toISOString().slice(0, 10);
}

// ===================== Đăng nhập =====================

router.post('/auth/login', loginLimiter, wrap(async (req, res) => {
    const username = v.str(req.body.username).toLowerCase();
    const password = typeof req.body.password === 'string' ? req.body.password : '';
    const r = await db.query('SELECT * FROM staff WHERE username = $1', [username]);
    const s = r.rows[0];
    if (!s || !s.active) throw unauthorized('Tên đăng nhập hoặc mật khẩu không đúng', 'WRONG_CREDENTIALS');
    if (s.locked_until && s.locked_until > new Date()) {
        throw locked('STAFF_LOCKED', `Tài khoản tạm khoá đến ${s.locked_until.toLocaleTimeString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })}`);
    }
    if (!(await bcrypt.compare(password, s.password_hash))) {
        await db.query(`UPDATE staff SET login_failed = login_failed + 1,
            locked_until = CASE WHEN login_failed + 1 >= $2 THEN now() + interval '15 minutes' END WHERE id = $1`, [s.id, MAX_FAILS]);
        throw unauthorized('Tên đăng nhập hoặc mật khẩu không đúng', 'WRONG_CREDENTIALS');
    }
    await db.query('UPDATE staff SET login_failed = 0, locked_until = NULL, last_login_at = now() WHERE id = $1', [s.id]);
    await db.query('INSERT INTO audit_logs (staff_id, staff_name, action, ip) VALUES ($1, $2, $3, $4)', [s.id, s.full_name, 'LOGIN', req.ip]);
    const token = jwt.sign({ sub: String(s.id), typ: 'staff', role: s.role }, config.jwtSecret, { expiresIn: STAFF_TTL });
    res.json({ token, staff: staffJson(s) });
}));

router.use(requireStaff);

router.get('/me', (req, res) => res.json(staffJson(req.staff)));

router.put('/me/password', wrap(async (req, res) => {
    if (!(await bcrypt.compare(String(req.body.currentPassword || ''), req.staff.password_hash))) {
        throw bad('WRONG_PASSWORD', 'Mật khẩu hiện tại không đúng');
    }
    const p = v.password(req.body.newPassword);
    await db.query('UPDATE staff SET password_hash = $1 WHERE id = $2', [await bcrypt.hash(p, 10), req.staff.id]);
    await audit(req, 'CHANGE_PASSWORD', 'staff:' + req.staff.id);
    res.json({ ok: true });
}));

// ===================== Tổng quan =====================

router.get('/dashboard', wrap(async (req, res) => {
    const q = async (sql, p = []) => (await db.query(sql, p)).rows[0];
    const [customers, today, pending, money7, chats, balance] = await Promise.all([
        q(`SELECT COUNT(*)::int AS total, COUNT(*) FILTER (WHERE created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh')::int AS new_today,
            COUNT(*) FILTER (WHERE status = 'locked')::int AS locked, COUNT(*) FILTER (WHERE ekyc_status = 'verified')::int AS verified FROM users`),
        q(`SELECT COUNT(*)::int AS count, COALESCE(SUM(amount), 0)::bigint AS volume FROM transactions
            WHERE direction = 'out' AND created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh'`),
        q(`SELECT (SELECT COUNT(*) FROM ekyc_requests WHERE status = 'pending')::int AS ekyc,
                  (SELECT COUNT(*) FROM loans WHERE status = 'pending')::int AS loans,
                  (SELECT COUNT(*) FROM credit_applications WHERE status = 'pending')::int AS credit`),
        db.query(`SELECT to_char(d, 'YYYY-MM-DD') AS day, COALESCE(SUM(t.amount), 0)::bigint AS volume, COUNT(t.id)::int AS count
            FROM generate_series((now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date - 6, (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, '1 day') d
            LEFT JOIN transactions t ON t.direction = 'out' AND (t.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date = d
            GROUP BY d ORDER BY d`),
        q(`SELECT COUNT(*) FILTER (WHERE status = 'open' AND unread_staff > 0)::int AS waiting FROM chat_threads`),
        q(`SELECT COALESCE(SUM(balance), 0)::bigint AS deposits FROM accounts`)
    ]);
    const loansOut = await q(`SELECT COALESCE(SUM(amount - paid_principal), 0)::bigint AS outstanding, COUNT(*)::int AS active FROM loans WHERE status = 'active'`);
    res.json({
        customers: { total: customers.total, newToday: customers.new_today, locked: customers.locked, verified: customers.verified },
        today: { count: today.count, volume: today.volume },
        pending: { ekyc: pending.ekyc, loans: pending.loans, credit: pending.credit, chats: chats.waiting },
        deposits: balance.deposits, loans: { outstanding: loansOut.outstanding, active: loansOut.active },
        last7Days: money7.rows
    });
}));

// ===================== Khách hàng =====================

function customerRow(u) {
    return {
        id: u.id, fullName: u.full_name, phone: u.phone, email: u.email, accountNo: u.account_no, balance: u.balance,
        ekycStatus: u.ekyc_status, status: u.status, lockReason: u.lock_reason, createdAt: u.created_at
    };
}

router.get('/customers', wrap(async (req, res) => {
    const { limit, offset } = page(req);
    const params = [];
    const where = [];
    const qs = v.str(req.query.q);
    if (qs) {
        params.push(`%${qs}%`);
        where.push(`(u.full_name ILIKE $1 OR u.phone LIKE $1 OR a.account_no LIKE $1 OR u.email ILIKE $1 OR u.id_number LIKE $1)`);
    }
    if (['active', 'locked'].includes(req.query.status)) {
        params.push(req.query.status);
        where.push(`u.status = $${params.length}`);
    }
    if (['none', 'pending', 'verified', 'rejected'].includes(req.query.ekyc)) {
        params.push(req.query.ekyc);
        where.push(`u.ekyc_status = $${params.length}`);
    }
    const w = where.length ? 'WHERE ' + where.join(' AND ') : '';
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM users u JOIN accounts a ON a.user_id = u.id ${w}`, params)).rows[0].n;
    const r = await db.query(`SELECT u.*, a.account_no, a.balance FROM users u JOIN accounts a ON a.user_id = u.id ${w}
        ORDER BY u.id DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map(customerRow), total });
}));

router.get('/customers/:id', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const u = (await db.query('SELECT u.*, a.account_no, a.balance, a.id AS account_id FROM users u JOIN accounts a ON a.user_id = u.id WHERE u.id = $1', [id])).rows[0];
    if (!u) throw notFound('Không tìm thấy khách hàng');
    const [tx, cs, ls, ss, sess, ek, wl] = await Promise.all([
        db.query('SELECT * FROM transactions WHERE account_id = $1 ORDER BY id DESC LIMIT 30', [u.account_id]),
        db.query('SELECT * FROM cards WHERE user_id = $1 ORDER BY id', [id]),
        db.query('SELECT * FROM loans WHERE user_id = $1 ORDER BY id DESC', [id]),
        db.query(`SELECT * FROM savings WHERE user_id = $1 ORDER BY id DESC`, [id]),
        db.query(`SELECT id, device_name, ip, created_at, last_used_at, revoked_at FROM sessions WHERE user_id = $1 ORDER BY last_used_at DESC LIMIT 10`, [id]),
        db.query('SELECT id, status, reason, created_at, reviewed_at FROM ekyc_requests WHERE user_id = $1 ORDER BY id DESC', [id]),
        db.query(`SELECT wallet, wallet_phone, daily_limit, enabled, status, linked_at FROM wallet_links WHERE user_id = $1 ORDER BY id DESC`, [id])
    ]);
    res.json({
        ...customerRow(u), dob: dateOnly(u.dob), gender: u.gender, idNumber: u.id_number, idIssued: dateOnly(u.id_issued),
        address: u.address, dailyLimit: u.daily_limit, hasFace: !!u.face_descriptor,
        transactions: tx.rows.map(ledger.toJson), cards: cs.rows.map((c) => ({ ...cards.cardJson(c), number: undefined })),
        loans: ls.rows.map((l) => loans.loanJson(l)),
        savings: ss.rows.map((s) => ({ code: s.code, months: s.months, rate: Number(s.rate), amount: s.amount, status: s.status, openedAt: s.opened_at })),
        sessions: sess.rows, ekyc: ek.rows, wallets: wl.rows
    });
}));

router.post('/customers/:id/lock', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do khoá tài khoản');
    const r = await db.tx(async (c) => {
        const u = await c.query(`UPDATE users SET status = 'locked', lock_reason = $2, updated_at = now() WHERE id = $1 RETURNING id`, [id, reason]);
        if (!u.rows.length) throw notFound('Không tìm thấy khách hàng');
        await c.query('UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL', [id]);
        return u.rows[0];
    });
    await audit(req, 'LOCK_CUSTOMER', 'user:' + r.id, reason);
    res.json({ ok: true });
}));

router.post('/customers/:id/unlock', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const r = await db.query(`UPDATE users SET status = 'active', lock_reason = NULL, login_failed = 0, login_locked_until = NULL,
        pin_failed = 0, pin_locked_until = NULL, updated_at = now() WHERE id = $1 RETURNING id`, [id]);
    if (!r.rows.length) throw notFound('Không tìm thấy khách hàng');
    await notify.add(db, id, { type: 'system', icon: 'shield', title: 'Tài khoản đã được mở khoá',
        body: 'Tài khoản của bạn đã hoạt động trở lại. Nếu cần hỗ trợ, vui lòng gọi 1900 1234.' });
    await audit(req, 'UNLOCK_CUSTOMER', 'user:' + id, v.str(req.body.reason).slice(0, 200) || null);
    res.json({ ok: true });
}));

// ===================== eKYC =====================

function ekycRow(e) {
    return {
        id: e.id, userId: e.user_id, fullName: e.full_name, phone: e.phone, idNumber: e.id_number, dob: dateOnly(e.dob),
        gender: e.gender, idIssued: dateOnly(e.id_issued), address: e.address, faceCheck: e.face_check, status: e.status,
        reason: e.reason, reviewedBy: e.reviewer, reviewedAt: e.reviewed_at, createdAt: e.created_at, accountName: e.account_name
    };
}

router.get('/ekyc', wrap(async (req, res) => {
    const status = ['pending', 'approved', 'rejected'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`SELECT e.*, u.phone, u.full_name AS account_name, s.full_name AS reviewer FROM ekyc_requests e
        JOIN users u ON u.id = e.user_id LEFT JOIN staff s ON s.id = e.reviewed_by
        WHERE e.status = $1 ORDER BY e.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 100`, [status]);
    res.json({ items: r.rows.map(ekycRow) });
}));

router.get('/ekyc/:id', wrap(async (req, res) => {
    const r = await db.query(`SELECT e.*, u.phone, u.full_name AS account_name, s.full_name AS reviewer FROM ekyc_requests e
        JOIN users u ON u.id = e.user_id LEFT JOIN staff s ON s.id = e.reviewed_by WHERE e.id = $1`, [parseInt(req.params.id, 10) || 0]);
    if (!r.rows.length) throw notFound('Không tìm thấy hồ sơ');
    res.json(ekycRow(r.rows[0]));
}));

// Ảnh hồ sơ (chỉ nhân viên xem được)
router.get('/ekyc/:id/image/:kind', wrap(async (req, res) => {
    const col = { front: 'front_path', back: 'back_path', selfie: 'selfie_path' }[req.params.kind];
    if (!col) throw notFound();
    const r = await db.query(`SELECT ${col} AS p FROM ekyc_requests WHERE id = $1`, [parseInt(req.params.id, 10) || 0]);
    if (!r.rows.length) throw notFound('Không tìm thấy ảnh');
    const file = uploads.resolve(r.rows[0].p);
    if (!fs.existsSync(file)) throw notFound('Ảnh không còn trên máy chủ');
    res.set('Cache-Control', 'private, no-store');
    res.sendFile(file);
}));

router.post('/ekyc/:id/approve', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const e = await db.tx(async (c) => {
        const row = (await c.query('SELECT * FROM ekyc_requests WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!row) throw notFound('Không tìm thấy hồ sơ');
        if (row.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
        const dup = await c.query('SELECT 1 FROM users WHERE id_number = $1 AND id <> $2', [row.id_number, row.user_id]);
        if (dup.rows.length) throw conflict('ID_EXISTS', 'Số CCCD đã được dùng cho tài khoản khác');
        await c.query(`UPDATE ekyc_requests SET status = 'approved', reviewed_by = $2, reviewed_at = now() WHERE id = $1`, [id, req.staff.id]);
        const u = (await c.query(`UPDATE users SET id_number = $2, dob = $3, gender = $4, id_issued = $5, address = $6, ekyc_status = 'verified',
            face_descriptor = COALESCE($7, face_descriptor), updated_at = now() WHERE id = $1 RETURNING *`,
            [row.user_id, row.id_number, row.dob, row.gender, row.id_issued, row.address, row.face_descriptor])).rows[0];
        await notify.add(c, row.user_id, { type: 'system', icon: 'shield', title: 'Xác thực CCCD thành công',
            body: `Hạn mức chuyển tiền đã được nâng lên ${money(u.daily_limit)} VND/ngày. Bạn có thể mở thẻ quốc tế, vay và dùng xác thực khuôn mặt.` });
        return row;
    });
    await audit(req, 'APPROVE_EKYC', 'ekyc:' + id, `user:${e.user_id} CCCD ${e.id_number}`);
    res.json({ ok: true });
}));

router.post('/ekyc/:id/reject', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const reason = v.str(req.body.reason).slice(0, 300);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do từ chối để khách hàng biết cần bổ sung gì');
    const e = await db.tx(async (c) => {
        const row = (await c.query('SELECT * FROM ekyc_requests WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!row) throw notFound('Không tìm thấy hồ sơ');
        if (row.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
        await c.query(`UPDATE ekyc_requests SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now() WHERE id = $1`, [id, reason, req.staff.id]);
        await c.query(`UPDATE users SET ekyc_status = 'rejected', updated_at = now() WHERE id = $1 AND ekyc_status = 'pending'`, [row.user_id]);
        await notify.add(c, row.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ xác thực CCCD chưa được duyệt',
            body: `Lý do: ${reason}. Vui lòng chụp lại và gửi hồ sơ mới.` });
        return row;
    });
    await audit(req, 'REJECT_EKYC', 'ekyc:' + id, `user:${e.user_id} – ${reason}`);
    res.json({ ok: true });
}));

// ===================== Khoản vay =====================

router.get('/loans', wrap(async (req, res) => {
    const status = ['pending', 'active', 'closed', 'rejected', 'cancelled'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`SELECT l.*, u.full_name, u.phone, a.account_no FROM loans l JOIN users u ON u.id = l.user_id
        JOIN accounts a ON a.user_id = u.id WHERE l.status = $1 ORDER BY l.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 200`, [status]);
    res.json({ items: r.rows.map((l) => ({ ...loans.loanJson(l), id: l.id, userId: l.user_id, fullName: l.full_name, phone: l.phone, accountNo: l.account_no })) });
}));

router.get('/loans/:id', wrap(async (req, res) => {
    const l = (await db.query(`SELECT l.*, u.full_name, u.phone, u.ekyc_status, u.created_at AS customer_since, a.account_no, a.balance
        FROM loans l JOIN users u ON u.id = l.user_id JOIN accounts a ON a.user_id = u.id WHERE l.id = $1`, [parseInt(req.params.id, 10) || 0])).rows[0];
    if (!l) throw notFound('Không tìm thấy hồ sơ vay');
    const other = await db.query(`SELECT COUNT(*) FILTER (WHERE status = 'active')::int AS active,
        COALESCE(SUM(amount - paid_principal) FILTER (WHERE status = 'active'), 0)::bigint AS outstanding FROM loans WHERE user_id = $1`, [l.user_id]);
    const s = loans.summary(l);
    const monthly = s.rows.length ? s.rows[0].total : 0;
    res.json({
        ...loans.loanJson(l, true), id: l.id, userId: l.user_id, fullName: l.full_name, phone: l.phone, accountNo: l.account_no, balance: l.balance,
        ekycStatus: l.ekyc_status, customerSince: l.customer_since, income: l.income, job: l.income_source, business: l.business,
        firstPayment: monthly, debtToIncome: l.income ? Number((monthly / l.income).toFixed(3)) : null,
        otherLoans: other.rows[0]
    });
}));

router.post('/loans/:id/approve', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const l = await db.tx((c) => loans.disburse(c, id, req.staff));
    await audit(req, 'APPROVE_LOAN', 'loan:' + l.code, `Giải ngân ${money(l.amount)} VND`);
    res.json(loans.loanJson(l, true));
}));

router.post('/loans/:id/reject', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const reason = v.str(req.body.reason).slice(0, 300);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do từ chối');
    const l = (await db.query(`UPDATE loans SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now()
        WHERE id = $1 AND status = 'pending' RETURNING *`, [id, reason, req.staff.id])).rows[0];
    if (!l) throw bad('NOT_PENDING', 'Hồ sơ không ở trạng thái chờ duyệt');
    await notify.add(db, l.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ vay chưa được duyệt',
        body: `Hồ sơ ${l.code}: ${reason}` });
    await audit(req, 'REJECT_LOAN', 'loan:' + l.code, reason);
    res.json(loans.loanJson(l));
}));

// ===================== Thẻ & thẻ tín dụng =====================

router.get('/credit-applications', wrap(async (req, res) => {
    const status = ['pending', 'approved', 'rejected'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`SELECT c.*, u.full_name, u.phone, u.ekyc_status FROM credit_applications c JOIN users u ON u.id = c.user_id
        WHERE c.status = $1 ORDER BY c.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 200`, [status]);
    res.json({ items: r.rows.map((a) => ({ ...cards.appJson(a), id: a.id, userId: a.user_id, fullName: a.full_name, phone: a.phone,
        ekycStatus: a.ekyc_status, incomeSource: a.income_source, job: a.job })) });
}));

router.post('/credit-applications/:id/approve', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const r = await db.tx(async (c) => {
        const a = (await c.query('SELECT * FROM credit_applications WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!a) throw notFound('Không tìm thấy hồ sơ');
        if (a.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
        const limit = req.body.limit ? v.amount(req.body.limit) : a.requested_limit;
        if (limit < 10000000 || limit > 100000000) throw bad('INVALID_LIMIT', 'Hạn mức từ 10 đến 100 triệu');
        const card = await cards.issue(c, a.user_id, 'platinum', { physical: true, creditLimit: limit });
        await c.query(`UPDATE credit_applications SET status = 'approved', approved_limit = $2, card_id = $3, reviewed_by = $4, reviewed_at = now()
            WHERE id = $1`, [id, limit, card.id, req.staff.id]);
        await notify.add(c, a.user_id, { type: 'system', icon: 'gift', title: 'Thẻ tín dụng đã được phê duyệt',
            body: `Thẻ Visa Platinum ${cards.masked(card.number)} hạn mức ${money(limit)} VND đã sẵn sàng trong mục Thẻ.` });
        return { a, limit };
    });
    await audit(req, 'APPROVE_CREDIT', 'credit:' + r.a.code, `Hạn mức ${money(r.limit)} VND`);
    res.json({ ok: true });
}));

router.post('/credit-applications/:id/reject', wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    const reason = v.str(req.body.reason).slice(0, 300);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do từ chối');
    const a = (await db.query(`UPDATE credit_applications SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now()
        WHERE id = $1 AND status = 'pending' RETURNING *`, [id, reason, req.staff.id])).rows[0];
    if (!a) throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
    await notify.add(db, a.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ thẻ tín dụng chưa được duyệt', body: `Hồ sơ ${a.code}: ${reason}` });
    await audit(req, 'REJECT_CREDIT', 'credit:' + a.code, reason);
    res.json({ ok: true });
}));

router.get('/cards', wrap(async (req, res) => {
    const { limit, offset } = page(req);
    const params = [];
    let where = `WHERE c.status <> 'closed'`;
    const qs = v.str(req.query.q);
    if (qs) {
        params.push(`%${qs}%`);
        where += ` AND (u.full_name ILIKE $1 OR u.phone LIKE $1 OR c.number LIKE $1)`;
    }
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM cards c JOIN users u ON u.id = c.user_id ${where}`, params)).rows[0].n;
    const r = await db.query(`SELECT c.*, u.full_name, u.phone FROM cards c JOIN users u ON u.id = c.user_id ${where}
        ORDER BY c.id DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map((c) => ({ ...cards.cardJson(c), userId: c.user_id, fullName: c.full_name, phone: c.phone })), total });
}));

router.post('/cards/:id/lock', wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do khoá thẻ');
    const c = (await db.query(`UPDATE cards SET status = 'locked', locked_by = 'bank', updated_at = now()
        WHERE id = $1 AND status IN ('active', 'locked') RETURNING *`, [parseInt(req.params.id, 10) || 0])).rows[0];
    if (!c) throw bad('CANNOT_LOCK', 'Không khoá được thẻ này');
    await notify.add(db, c.user_id, { type: 'system', icon: 'alert', title: 'Thẻ bị tạm khoá',
        body: `Thẻ ${cards.masked(c.number)} đã bị ngân hàng tạm khoá. Vui lòng gọi 1900 1234 để được hỗ trợ.` });
    await audit(req, 'LOCK_CARD', 'card:' + c.id, reason);
    res.json({ ok: true });
}));

router.post('/cards/:id/unlock', wrap(async (req, res) => {
    const c = (await db.query(`UPDATE cards SET status = 'active', locked_by = NULL, updated_at = now()
        WHERE id = $1 AND status = 'locked' RETURNING *`, [parseInt(req.params.id, 10) || 0])).rows[0];
    if (!c) throw bad('CANNOT_UNLOCK', 'Thẻ không ở trạng thái khoá');
    await notify.add(db, c.user_id, { type: 'system', icon: 'shield', title: 'Thẻ đã được mở khoá', body: `Thẻ ${cards.masked(c.number)} đã hoạt động trở lại.` });
    await audit(req, 'UNLOCK_CARD', 'card:' + c.id);
    res.json({ ok: true });
}));

// ===================== Giao dịch =====================

router.get('/transactions', wrap(async (req, res) => {
    const { limit, offset } = page(req);
    const params = [];
    const where = [];
    const add = (sql, val) => {
        params.push(val);
        where.push(sql.replace('?', '$' + params.length));
    };
    const qs = v.str(req.query.q);
    if (qs) {
        params.push(`%${qs}%`);
        const i = params.length;
        where.push(`(t.code ILIKE $${i} OR t.note ILIKE $${i} OR t.counterparty_name ILIKE $${i} OR u.full_name ILIKE $${i} OR a.account_no LIKE $${i})`);
    }
    if (req.query.type) add('t.type = ?', v.str(req.query.type));
    if (['in', 'out'].includes(req.query.direction)) add('t.direction = ?', req.query.direction);
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.from || '')) add('t.created_at >= ?', `${req.query.from}T00:00:00+07:00`);
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.to || '')) add('t.created_at <= ?', `${req.query.to}T23:59:59.999+07:00`);
    if (req.query.min) add('t.amount >= ?', Number(req.query.min) || 0);
    const w = where.length ? 'WHERE ' + where.join(' AND ') : '';
    const base = `FROM transactions t JOIN accounts a ON a.id = t.account_id JOIN users u ON u.id = a.user_id ${w}`;
    const total = (await db.query(`SELECT COUNT(*)::int AS n ${base}`, params)).rows[0].n;
    const r = await db.query(`SELECT t.*, u.full_name, u.id AS user_id, a.account_no ${base} ORDER BY t.id DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map((t) => ({ ...ledger.toJson(t), userId: t.user_id, fullName: t.full_name, accountNo: t.account_no })), total });
}));

// ===================== Chat hỗ trợ =====================

router.get('/chats', wrap(async (req, res) => {
    const status = req.query.status === 'closed' ? 'closed' : 'open';
    const r = await db.query(`SELECT t.*, u.full_name, u.phone,
        (SELECT body FROM chat_messages m WHERE m.user_id = t.user_id ORDER BY id DESC LIMIT 1) AS last_body,
        (SELECT sender FROM chat_messages m WHERE m.user_id = t.user_id ORDER BY id DESC LIMIT 1) AS last_sender
        FROM chat_threads t JOIN users u ON u.id = t.user_id WHERE t.status = $1 ORDER BY t.last_message_at DESC LIMIT 100`, [status]);
    res.json({ items: r.rows.map((t) => ({ userId: t.user_id, fullName: t.full_name, phone: t.phone, status: t.status,
        unread: t.unread_staff, lastMessageAt: t.last_message_at, lastBody: t.last_body, lastSender: t.last_sender })) });
}));

router.get('/chats/:userId/messages', wrap(async (req, res) => {
    const userId = parseInt(req.params.userId, 10) || 0;
    const after = parseInt(req.query.after, 10) || 0;
    const r = await db.query('SELECT * FROM chat_messages WHERE user_id = $1 AND id > $2 ORDER BY id LIMIT 300', [userId, after]);
    await db.query('UPDATE chat_threads SET unread_staff = 0 WHERE user_id = $1', [userId]);
    res.json({ items: r.rows.map(chat.msgJson) });
}));

// Ảnh khách gửi trong chat
router.get('/chats/images/:id', wrap(async (req, res) => {
    const r = await db.query('SELECT image_path FROM chat_messages WHERE id = $1', [parseInt(req.params.id, 10) || 0]);
    if (!r.rows.length || !r.rows[0].image_path) throw notFound('Không tìm thấy ảnh');
    res.set('Cache-Control', 'private, no-store');
    res.sendFile(uploads.resolve(r.rows[0].image_path));
}));

router.post('/chats/:userId/messages', wrap(async (req, res) => {
    const userId = parseInt(req.params.userId, 10) || 0;
    const body = v.str(req.body.body);
    if (!body) throw bad('EMPTY_MESSAGE', 'Nhập nội dung tin nhắn');
    if (body.length > 1000) throw bad('MESSAGE_TOO_LONG', 'Tin nhắn tối đa 1000 ký tự');
    const t = await db.query('SELECT 1 FROM chat_threads WHERE user_id = $1', [userId]);
    if (!t.rows.length) throw notFound('Không tìm thấy cuộc trò chuyện');
    const name = req.staff.full_name.split(' ').slice(-1)[0];
    const m = (await db.query(`INSERT INTO chat_messages (user_id, sender, staff_id, staff_name, body) VALUES ($1, 'staff', $2, $3, $4) RETURNING *`,
        [userId, req.staff.id, name, body])).rows[0];
    await db.query(`UPDATE chat_threads SET staff_id = $2, last_message_at = now(), unread_user = unread_user + 1, status = 'open' WHERE user_id = $1`,
        [userId, req.staff.id]);
    push.sendToUser(userId, { title: `Nhân viên ${name} đã trả lời`, body: body.slice(0, 150), data: { type: 'chat' } }).catch(() => {});
    res.status(201).json(chat.msgJson(m));
}));

router.post('/chats/:userId/close', wrap(async (req, res) => {
    const userId = parseInt(req.params.userId, 10) || 0;
    await db.query(`INSERT INTO chat_messages (user_id, sender, body) VALUES ($1, 'system', 'Cuộc trò chuyện đã kết thúc. Cảm ơn bạn đã liên hệ Banking App!')`, [userId]);
    await db.query(`UPDATE chat_threads SET status = 'closed', unread_staff = 0 WHERE user_id = $1`, [userId]);
    await audit(req, 'CLOSE_CHAT', 'user:' + userId);
    res.json({ ok: true });
}));

// ===================== Thông báo hàng loạt =====================

router.post('/notifications/broadcast', wrap(async (req, res) => {
    const title = v.str(req.body.title).slice(0, 100);
    const body = v.str(req.body.body).slice(0, 300);
    if (!title || !body) throw bad('MISSING_FIELDS', 'Nhập tiêu đề và nội dung');
    const type = req.body.type === 'system' ? 'system' : 'promo';
    const r = await db.query(`INSERT INTO notifications (user_id, type, title, body, icon)
        SELECT id, $1, $2, $3, $4 FROM users WHERE status = 'active'`, [type, title, body, type === 'promo' ? 'gift' : 'info']);
    await audit(req, 'BROADCAST', null, `${title} (${r.rowCount} khách hàng)`);
    res.json({ sent: r.rowCount });
}));

// ===================== Nhân viên & nhật ký (quản trị viên) =====================

router.get('/audit-logs', wrap(async (req, res) => {
    const { limit, offset } = page(req);
    const total = (await db.query('SELECT COUNT(*)::int AS n FROM audit_logs')).rows[0].n;
    const r = await db.query(`SELECT * FROM audit_logs ORDER BY id DESC LIMIT ${limit} OFFSET ${offset}`);
    res.json({ items: r.rows.map((a) => ({ id: a.id, staffName: a.staff_name, action: a.action, target: a.target, detail: a.detail, ip: a.ip, createdAt: a.created_at })), total });
}));

router.get('/staff', requireAdmin, wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM staff ORDER BY id');
    res.json({ items: r.rows.map(staffJson) });
}));

router.post('/staff', requireAdmin, wrap(async (req, res) => {
    const username = v.str(req.body.username).toLowerCase();
    if (!/^[a-z0-9_.]{3,30}$/.test(username)) throw bad('INVALID_USERNAME', 'Tên đăng nhập 3–30 ký tự: chữ thường, số, dấu chấm, gạch dưới');
    const fullName = v.fullName(req.body.fullName);
    const role = req.body.role === 'admin' ? 'admin' : 'staff';
    const password = v.password(req.body.password);
    try {
        const r = await db.query('INSERT INTO staff (username, full_name, role, password_hash) VALUES ($1,$2,$3,$4) RETURNING *',
            [username, fullName, role, await bcrypt.hash(password, 10)]);
        await audit(req, 'CREATE_STAFF', 'staff:' + r.rows[0].id, `${username} (${role})`);
        res.status(201).json(staffJson(r.rows[0]));
    } catch (e) {
        if (e.code === '23505') throw conflict('USERNAME_EXISTS', 'Tên đăng nhập đã tồn tại');
        throw e;
    }
}));

router.patch('/staff/:id', requireAdmin, wrap(async (req, res) => {
    const id = parseInt(req.params.id, 10) || 0;
    if (id === Number(req.staff.id) && req.body.active === false) throw bad('CANNOT_DISABLE_SELF', 'Không thể tự vô hiệu hoá tài khoản của mình');
    const sets = [];
    const params = [id];
    if (typeof req.body.active === 'boolean') {
        params.push(req.body.active);
        sets.push(`active = $${params.length}`);
    }
    if (req.body.password) {
        params.push(await bcrypt.hash(v.password(req.body.password), 10));
        sets.push(`password_hash = $${params.length}, login_failed = 0, locked_until = NULL`);
    }
    if (!sets.length) throw bad('NOTHING_TO_UPDATE', 'Không có thay đổi');
    const r = await db.query(`UPDATE staff SET ${sets.join(', ')} WHERE id = $1 RETURNING *`, params);
    if (!r.rows.length) throw notFound('Không tìm thấy nhân viên');
    await audit(req, 'UPDATE_STAFF', 'staff:' + id, JSON.stringify({ active: req.body.active, password: !!req.body.password }));
    res.json(staffJson(r.rows[0]));
}));

module.exports = { router };
