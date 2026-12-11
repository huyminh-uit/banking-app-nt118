/** Hồ sơ khách hàng: tra cứu, xem toàn cảnh 1 khách, xem dữ liệu đã che (có ghi nhật ký), ghi chú nội bộ, khoá / đề nghị mở khoá. */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const ledger = require('../services/ledger');
const cards = require('../routes/cards');
const loans = require('../routes/loans');
const approvals = require('./approvals');
const { can, has } = require('./rbac');
const { page, intParam, dateOnly, maskPhone, maskEmail, maskId, maskAddress, log } = require('./util');
const { bad, notFound } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

/** 1 dòng trong danh sách khách hàng, SĐT và email đã che. */
function row(u) {
    return {
        id: u.id, fullName: u.full_name, phone: maskPhone(u.phone), email: maskEmail(u.email), accountNo: u.account_no, balance: u.balance,
        ekycStatus: u.ekyc_status, status: u.status, lockReason: u.lock_reason, createdAt: u.created_at
    };
}

// GET /admin/customers?q=&status=&ekyc=&page= — tra cứu khách hàng theo tên, SĐT, số tài khoản, email hoặc số CCCD.
// Tìm thì tìm trên dữ liệu thật nhưng kết quả trả về vẫn là dữ liệu đã che
router.get('/customers', can('customers.view'), wrap(async (req, res) => {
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
    res.json({ items: r.rows.map(row), total });
}));

/** Lấy khách hàng kèm tài khoản thanh toán, không có thì 404. */
async function load(id) {
    const u = (await db.query('SELECT u.*, a.account_no, a.balance, a.id AS account_id FROM users u JOIN accounts a ON a.user_id = u.id WHERE u.id = $1', [id])).rows[0];
    if (!u) throw notFound('Không tìm thấy khách hàng');
    return u;
}

// Toàn cảnh 1 khách hàng (dữ liệu cá nhân đã che)
router.get('/customers/:id', can('customers.view'), wrap(async (req, res) => {
    const id = intParam(req.params.id);
    const u = await load(id);
    const [tx, cs, ls, ss, sess, ek, wl, notes, cases, alerts, pending, totals] = await Promise.all([
        db.query('SELECT * FROM transactions WHERE account_id = $1 ORDER BY id DESC LIMIT 30', [u.account_id]),
        db.query('SELECT * FROM cards WHERE user_id = $1 ORDER BY id', [id]),
        db.query('SELECT * FROM loans WHERE user_id = $1 ORDER BY id DESC', [id]),
        db.query(`SELECT * FROM savings WHERE user_id = $1 ORDER BY id DESC`, [id]),
        db.query(`SELECT id, device_name, ip, created_at, last_used_at, revoked_at FROM sessions WHERE user_id = $1 ORDER BY last_used_at DESC LIMIT 10`, [id]),
        db.query(`SELECT e.id, e.status, e.reason, e.created_at, e.reviewed_at, s.full_name AS reviewer FROM ekyc_requests e
            LEFT JOIN staff s ON s.id = e.reviewed_by WHERE e.user_id = $1 ORDER BY e.id DESC`, [id]),
        db.query(`SELECT wallet, wallet_phone, daily_limit, enabled, status, linked_at FROM wallet_links WHERE user_id = $1 ORDER BY id DESC`, [id]),
        db.query('SELECT * FROM customer_notes WHERE user_id = $1 ORDER BY id DESC LIMIT 50', [id]),
        db.query('SELECT id, code, category, status, created_at, due_at FROM cases WHERE user_id = $1 ORDER BY id DESC LIMIT 20', [id]),
        db.query('SELECT id, rule, severity, detail, status, created_at FROM alerts WHERE user_id = $1 ORDER BY id DESC LIMIT 20', [id]),
        db.query(`SELECT id, code FROM approvals WHERE user_id = $1 AND type = 'customer_unlock' AND status = 'pending'`, [id]),
        db.query(`SELECT COALESCE(SUM(amount) FILTER (WHERE direction = 'in'), 0)::bigint AS tin, COALESCE(SUM(amount) FILTER (WHERE direction = 'out'), 0)::bigint AS tout,
            COUNT(*)::int AS n FROM transactions WHERE account_id = $1 AND created_at > now() - interval '30 days'`, [u.account_id])
    ]);
    res.json({
        ...row(u), dob: dateOnly(u.dob), gender: u.gender, idNumber: maskId(u.id_number), idIssued: dateOnly(u.id_issued),
        address: maskAddress(u.address), dailyLimit: u.daily_limit, hasFace: !!u.face_descriptor,
        canReveal: has(req.staff, 'customers.reveal'),
        last30Days: { count: totals.rows[0].n, in: totals.rows[0].tin, out: totals.rows[0].tout },
        transactions: tx.rows.map(ledger.toJson), cards: cs.rows.map((c) => ({ ...cards.cardJson(c), number: undefined })),
        loans: ls.rows.map((l) => ({ ...loans.loanJson(l), id: l.id })),
        savings: ss.rows.map((s) => ({ code: s.code, months: s.months, rate: Number(s.rate), amount: s.amount, status: s.status, openedAt: s.opened_at })),
        sessions: sess.rows, ekyc: ek.rows, wallets: wl.rows.map((w) => ({ ...w, wallet_phone: maskPhone(w.wallet_phone) })),
        notes: notes.rows.map((n) => ({ id: n.id, staffName: n.staff_name, body: n.body, createdAt: n.created_at })),
        cases: cases.rows, alerts: alerts.rows, pendingUnlock: pending.rows[0] || null
    });
}));

// Xem đầy đủ dữ liệu cá nhân: phải nêu lý do, mỗi lần xem đều ghi nhật ký
router.post('/customers/:id/reveal', can('customers.reveal'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (reason.length < 5) throw bad('REASON_REQUIRED', 'Nhập lý do cần xem thông tin đầy đủ (ít nhất 5 ký tự)');
    const u = await load(intParam(req.params.id));
    await log(req, 'REVEAL_PII', 'user:' + u.id, reason);
    res.json({ phone: u.phone, email: u.email, idNumber: u.id_number, address: u.address });
}));

// POST /admin/customers/:id/notes — thêm ghi chú nội bộ về khách (khách không thấy). Ghi chú không sửa, không xoá
// được
router.post('/customers/:id/notes', can('customers.note'), wrap(async (req, res) => {
    const body = v.str(req.body.body).slice(0, 1000);
    if (!body) throw bad('EMPTY_NOTE', 'Nhập nội dung ghi chú');
    const u = await load(intParam(req.params.id));
    const n = (await db.query('INSERT INTO customer_notes (user_id, staff_id, staff_name, body) VALUES ($1,$2,$3,$4) RETURNING *',
        [u.id, req.staff.id, req.staff.full_name, body])).rows[0];
    await log(req, 'ADD_NOTE', 'user:' + u.id, body.slice(0, 200));
    res.status(201).json({ id: n.id, staffName: n.staff_name, body: n.body, createdAt: n.created_at });
}));

/** Khoá tài khoản khách: làm ngay được (để chặn rủi ro kịp thời), đăng xuất mọi thiết bị của khách. */
async function lockCustomer(req, id, reason) {
    const before = await load(id);
    await db.tx(async (c) => {
        await c.query(`UPDATE users SET status = 'locked', lock_reason = $2, updated_at = now() WHERE id = $1`, [id, reason]);
        await c.query('UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL', [id]);
    });
    await log(req, 'LOCK_CUSTOMER', 'user:' + id, reason, { before: { status: before.status }, after: { status: 'locked' } });
}

// POST /admin/customers/:id/lock — khoá tài khoản khách, bắt buộc có lý do. Khoá thì 1 người làm được ngay vì là thao
// tác bảo vệ; MỞ khoá thì phải lập yêu cầu và có người duyệt (route bên dưới)
router.post('/customers/:id/lock', can('customers.lock'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do khoá tài khoản');
    await lockCustomer(req, intParam(req.params.id), reason);
    res.json({ ok: true });
}));

// Mở khoá phải qua phê duyệt (người đề nghị không tự mở được)
router.post('/customers/:id/unlock-request', can('customers.unlock.request'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 300);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập căn cứ đề nghị mở khoá (vd đã xác minh khách hàng tại quầy)');
    const u = await load(intParam(req.params.id));
    if (u.status !== 'locked') throw bad('NOT_LOCKED', 'Tài khoản không ở trạng thái khoá');
    const a = await approvals.create(req, {
        type: 'customer_unlock', userId: u.id, refType: 'user', refId: u.id, level: 'supervisor',
        summary: `Mở khoá tài khoản ${u.full_name} (${u.account_no}). Lý do khoá: ${u.lock_reason || '—'}`, note: reason
    });
    res.status(201).json({ approvalCode: a.code });
}));

module.exports = { router, lockCustomer };
