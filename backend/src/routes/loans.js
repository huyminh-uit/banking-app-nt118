/**
 * API /loans: sản phẩm vay, nộp hồ sơ, xem khoản vay + lịch trả nợ, trả kỳ, tất toán trước hạn, tự động trích nợ, huỷ
 * hồ sơ. Kèm 2 hàm chạy nền (tự trích nợ, nhắc nợ) và hàm giải ngân mà web nội bộ gọi khi hồ sơ được duyệt.
 * Vòng đời 1 khoản vay: pending (khách nộp hồ sơ) → nhân viên thẩm định → active (đã giải ngân, đang trả) → closed
 * (trả hết). Ngoài ra pending → rejected (bị từ chối) hoặc cancelled (khách tự huỷ).
 * Điểm cần nắm: lịch trả nợ KHÔNG lưu trong CSDL. Bảng loans chỉ lưu số tiền, kỳ hạn, lãi suất, cách trả, ngày kỳ đầu
 * và đã trả mấy kỳ; mỗi lần cần là tính lại toàn bộ lịch bằng loanCalc.schedule(). Cùng đầu vào luôn ra cùng lịch nên
 * không sợ lệch, và không phải cập nhật mấy chục dòng mỗi lần trả.
 */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const documents = require('./documents');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const calc = require('../services/loanCalc');
const loanProducts = require('../services/loanProducts');
const scoring = require('../services/scoring');
const params = require('../admin/params');
const { verify } = require('../utils/tokens');
const { money, txCode } = require('../utils/format');
const { bad, forbidden, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const PREPAY_FEE = 0.01; // tất toán trước hạn: phí 1% dư nợ gốc

/** Đưa ngày về dạng 'YYYY-MM-DD' theo giờ Việt Nam, nhận cả chuỗi lẫn Date. */
function dateOnly(d) {
    if (!d) return null;
    if (typeof d === 'string') return d.slice(0, 10);
    const vn = new Date(d.getTime() + 7 * 3600 * 1000);
    return vn.toISOString().slice(0, 10);
}

/** Hôm nay theo giờ Việt Nam, dạng 'YYYY-MM-DD'. */
function todayVN() {
    return new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);
}

/**
 * Tính mọi số liệu hiện tại của khoản vay từ lịch trả nợ: dư nợ gốc còn lại, kỳ tiếp theo (dòng thứ paid_periods
 * trong lịch), số ngày quá hạn, lãi phạt và nhóm nợ.
 * Lãi phạt chỉ tính cho kỳ đang nợ = gốc của kỳ đó × lãi suất trong hạn × hệ số phạt × số ngày chậm / 365. Hệ số phạt
 * là tham số loan.late_factor, đổi được trên web nội bộ (trang Tham số).
 */
function summary(l) {
    const rows = calc.schedule(l.amount, l.months, Number(l.rate), l.method, l.first_due ? dateOnly(l.first_due) : null);
    const remainingPrincipal = l.status === 'active' ? l.amount - l.paid_principal : 0;
    const next = l.status === 'active' && l.paid_periods < rows.length ? rows[l.paid_periods] : null;
    const overdueDays = next && next.dueDate ? Math.max(0, Math.round((Date.parse(todayVN()) - Date.parse(next.dueDate)) / 86400000)) : 0;
    // Lãi phạt = gốc của kỳ quá hạn × lãi suất trong hạn × hệ số phạt × số ngày chậm / 365
    const lateFee = overdueDays > 0
        ? Math.round(next.principal * Number(l.rate) / 100 * params.peek('loan.late_factor') * overdueDays / 365) : 0;
    return { rows, remainingPrincipal, next, overdue: overdueDays > 0, overdueDays, lateFee, debtGroup: scoring.debtGroup(overdueDays) };
}

/**
 * Đổi khoản vay sang JSON cho app. withRows = true thì kèm cả lịch trả nợ từng kỳ (dùng cho màn chi tiết; danh sách
 * thì không cần). settleAmount = số tiền phải trả nếu tất toán ngay: gốc còn lại + phí 1%.
 */
function loanJson(l, withRows = false) {
    const s = summary(l);
    const out = {
        code: l.code, product: l.product, productName: (calc.PRODUCTS[l.product] || { name: l.product }).name, amount: l.amount,
        months: l.months, rate: Number(l.rate), method: l.method, purpose: l.purpose, status: l.status, reason: l.reason,
        firstDue: dateOnly(l.first_due), paidPeriods: l.paid_periods, paidPrincipal: l.paid_principal, paidInterest: l.paid_interest,
        remainingPrincipal: s.remainingPrincipal, autoDebit: l.auto_debit, next: s.next, overdue: s.overdue,
        overdueDays: s.overdueDays, lateFee: s.lateFee, debtGroup: s.debtGroup, debtGroupName: l.status === 'active' ? scoring.GROUPS[s.debtGroup] : null,
        settleAmount: l.status === 'active' ? s.remainingPrincipal + Math.round(s.remainingPrincipal * PREPAY_FEE) : 0,
        createdAt: l.created_at, disbursedAt: l.disbursed_at, closedAt: l.closed_at, collateral: l.collateral
    };
    if (withRows) out.schedule = s.rows.map((r) => ({ ...r, paid: r.index <= l.paid_periods }));
    return out;
}

/**
 * Lấy khoản vay theo mã hồ sơ, chỉ khi là của người đang đăng nhập. lock = true thì khoá dòng (dùng bên trong
 * transaction trước khi trả nợ).
 */
async function myLoan(userId, code, client = db, lock = false) {
    const r = await client.query(`SELECT * FROM loans WHERE code = $1 AND user_id = $2${lock ? ' FOR UPDATE' : ''}`, [v.str(code), userId]);
    if (!r.rows.length) throw notFound('Không tìm thấy khoản vay');
    return r.rows[0];
}

// GET /loans — tất cả hồ sơ/khoản vay
router.get('/', wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM loans WHERE user_id = $1 ORDER BY id DESC', [req.user.id]);
    res.json({ items: r.rows.map((l) => loanJson(l)) });
}));

// GET /loans/products — sản phẩm vay (lãi suất, kỳ hạn)
// Chỉ trả các sản phẩm đang nhận hồ sơ; danh mục do ngân hàng quản lý trên web nội bộ (mục Sản phẩm vay)
router.get('/products', wrap(async (req, res) => {
    await loanProducts.ensure();
    res.json({
        products: loanProducts.active(),
        unsecuredMax: calc.UNSECURED_MAX, savingsDiscount: calc.SAVINGS_DISCOUNT, payDay: calc.PAY_DAY, prepayFee: PREPAY_FEE
    });
}));

// GET /loans/:code — chi tiết + lịch trả nợ
router.get('/:code', wrap(async (req, res) => {
    res.json(loanJson(await myLoan(req.user.id, req.params.code), true));
}));

/**
 * Gom dữ liệu hiện có của khách rồi chấm điểm hồ sơ bằng services/scoring.js: tiền trả hằng tháng của khoản đang xin,
 * tiền đang phải trả cho các khoản vay khác, có đang quá hạn không, đã tất toán mấy khoản, tổng tiền gửi (tài khoản +
 * sổ tiết kiệm), tuổi tài khoản.
 * Dùng lúc nộp hồ sơ, và khi nhân viên mở hồ sơ cũ chưa có điểm.
 */
async function scoreFor(u, l) {
    const monthly = calc.schedule(l.amount, l.months, Number(l.rate), l.method, null)[0].total;
    const others = (await db.query(`SELECT * FROM loans WHERE user_id = $1 AND status IN ('active', 'closed')`, [u.id])).rows;
    let otherMonthly = 0, overdueNow = false, closedLoans = 0;
    for (const o of others) {
        if (o.status === 'closed') {
            closedLoans++;
            continue;
        }
        const s = summary(o);
        if (s.next) otherMonthly += s.next.total;
        if (s.overdue) overdueNow = true;
    }
    const money2 = (await db.query(`SELECT (SELECT COALESCE(SUM(balance), 0) FROM accounts WHERE user_id = $1)
        + (SELECT COALESCE(SUM(amount), 0) FROM savings WHERE user_id = $1 AND status = 'open') AS liquid`, [u.id])).rows[0];
    return scoring.score({
        income: l.income || 0, monthlyPayment: monthly, otherMonthly, amount: l.amount, liquid: Number(money2.liquid),
        accountAgeDays: Math.floor((Date.now() - new Date(u.created_at).getTime()) / 86400000),
        closedLoans, overdueNow, collateral: l.collateral, idNumber: u.id_number
    });
}

/**
 * POST /loans — nộp hồ sơ vay (ký hợp đồng điện tử bằng OTP email: verifyToken purpose "confirm").
 * body: product, amount, months, method, purpose, income, job, reference, collateral (none|savings|realestate),
 *       savingsCode, business {name, field, taxCode, revenue}, documentIds [mã giấy tờ đã tải lên qua POST /documents], verifyToken
 */
router.post('/', wrap(async (req, res) => {
    const u = req.user;
    const t = verify(req.body.verifyToken, 'otp');
    if (!t || t.purpose !== 'confirm' || t.uid !== String(u.id)) {
        throw forbidden('OTP_REQUIRED', 'Vui lòng xác thực OTP để ký hợp đồng');
    }
    if (u.ekyc_status !== 'verified') throw forbidden('EKYC_REQUIRED', 'Vui lòng xác thực CCCD trước khi vay');

    await loanProducts.ensure();
    const productKey = v.str(req.body.product);
    const p = calc.PRODUCTS[productKey];
    if (!p) throw bad('INVALID_PRODUCT', 'Sản phẩm vay không hợp lệ');
    if (p.status !== 'active') throw bad('PRODUCT_STOPPED', 'Sản phẩm vay này đã ngừng nhận hồ sơ mới');
    const amount = v.amount(req.body.amount);
    if (amount < p.min || amount > p.max) throw bad('INVALID_AMOUNT', `Số tiền vay từ ${money(p.min)} đến ${money(p.max)} VND`);
    const months = Number(req.body.months);
    if (!p.terms.includes(months)) throw bad('INVALID_TERM', 'Kỳ hạn không hợp lệ');
    const method = req.body.method === 'equal' ? 'equal' : 'declining';

    let rate = p.rate;
    let collateral = null;
    const col = v.str(req.body.collateral);
    if (p.kind === 'business') {
        if (col === 'savings') {
            const code = v.str(req.body.savingsCode);
            const s = (await db.query(`SELECT * FROM savings WHERE user_id = $1 AND status = 'open' ${code ? 'AND code = $2' : ''}
                ORDER BY amount DESC LIMIT 1`, code ? [u.id, code] : [u.id])).rows[0];
            if (!s) throw bad('NO_SAVINGS', 'Bạn chưa có sổ tiết kiệm để thế chấp');
            collateral = 'Sổ tiết kiệm ' + s.code;
            rate -= calc.SAVINGS_DISCOUNT;
        } else if (col === 'realestate') {
            collateral = 'Bất động sản (thẩm định tại chi nhánh)';
        } else if (amount > calc.UNSECURED_MAX) {
            throw bad('NEED_COLLATERAL', `Vay trên ${money(calc.UNSECURED_MAX)} VND cần tài sản đảm bảo`);
        }
    }
    const pending = await db.query(`SELECT COUNT(*)::int AS n FROM loans WHERE user_id = $1 AND status = 'pending'`, [u.id]);
    if (pending.rows[0].n >= 2) throw bad('TOO_MANY_PENDING', 'Bạn đang có 2 hồ sơ chờ duyệt, vui lòng đợi kết quả');

    const biz = req.body.business && typeof req.body.business === 'object' ? {
        name: v.str(req.body.business.name).slice(0, 100), field: v.str(req.body.business.field).slice(0, 60),
        taxCode: v.digits(req.body.business.taxCode).slice(0, 13), revenue: Number(req.body.business.revenue) || 0
    } : null;
    const vn = new Date(Date.now() + 7 * 3600 * 1000);
    const code = `VAY-${String(vn.getUTCFullYear()).slice(2)}${String(vn.getUTCMonth() + 1).padStart(2, '0')}${String(vn.getUTCDate()).padStart(2, '0')}-${crypto.randomInt(1000, 9999)}`;

    const income = Number(req.body.income) || null;
    const score = await scoreFor(u, { amount, months, rate, method, income, collateral });
    const loan = await db.tx(async (c) => {
        const r = await c.query(
            `INSERT INTO loans (code, user_id, product, amount, months, rate, method, purpose, income, income_source, collateral, business, score)
             VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13) RETURNING *`,
            [code, u.id, productKey, amount, months, rate, method, v.str(req.body.purpose).slice(0, 200) || null,
                income, v.str(req.body.job).slice(0, 60) || null, collateral, biz, score]);
        // Giấy tờ bắt buộc: vay tiêu dùng cần sao kê lương, vay kinh doanh cần giấy đăng ký hộ kinh doanh
        await documents.attach(c, u.id, req.body.documentIds, { loanId: r.rows[0].id, required: [p.kind === 'business' ? 'business_license' : 'salary'] });
        await notify.add(c, u.id, {
            type: 'system', icon: 'info', title: 'Đã nhận hồ sơ vay',
            body: `Hồ sơ ${code} (${money(amount)} VND, ${months} tháng) đang được thẩm định trong 1–2 ngày làm việc.`
        });
        return r.rows[0];
    });
    res.status(201).json(loanJson(loan, true));
}));

/**
 * Trả 1 kỳ, dùng chung cho khách bấm trả và cho hệ thống tự trích nợ. Số tiền = gốc + lãi của kỳ + lãi phạt nếu đang
 * quá hạn. Ghi sổ cái 1 dòng tiền ra rồi cộng dồn vào các cột đã trả của khoản vay; trả xong kỳ cuối thì khoản vay tự
 * đóng.
 * Nơi gọi phải truyền dòng loans đã khoá FOR UPDATE, không thì bấm 2 lần sẽ trả 2 kỳ. Trả về khoản vay sau khi trả.
 */
async function payPeriod(c, l, { auto = false } = {}) {
    const s = summary(l);
    if (!s.next) throw bad('NOTHING_DUE', 'Khoản vay đã trả hết');
    const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [l.user_id])).rows[0].id);
    const due = s.next.total + s.lateFee;
    if (acc.balance < due) {
        throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ để trả kỳ ${s.next.index} (${money(due)} VND)`, { balance: acc.balance });
    }
    const tx = await ledger.post(c, acc, {
        code: txCode('LN'), direction: 'out', amount: due, type: 'loan', channel: 'system',
        counterpartyName: 'BANKING APP - KHOAN VAY',
        note: `${auto ? 'Tu dong trich no' : 'Tra no'} ky ${s.next.index} khoan vay ${l.code}` + (s.lateFee ? ` (gom lai phat ${money(s.lateFee)})` : ''),
        category: 'Trả nợ'
    });
    await notify.balanceChange(c, l.user_id, tx);
    const done = l.paid_periods + 1 >= l.months;
    const r = await c.query(
        `UPDATE loans SET paid_periods = paid_periods + 1, paid_principal = paid_principal + $2, paid_interest = paid_interest + $3,
            late_fee_paid = late_fee_paid + $5,
            status = CASE WHEN $4 THEN 'closed' ELSE status END, closed_at = CASE WHEN $4 THEN now() ELSE closed_at END
         WHERE id = $1 RETURNING *`, [l.id, s.next.principal, s.next.interest, done, s.lateFee]);
    if (done) {
        await notify.add(c, l.user_id, { type: 'system', icon: 'shield', title: 'Đã tất toán khoản vay',
            body: `Khoản vay ${l.code} đã trả hết. Cảm ơn bạn đã sử dụng dịch vụ.` });
    }
    return r.rows[0];
}

// POST /loans/:code/pay — trả kỳ tiếp theo (cần PIN)
router.post('/:code/pay', wrap(async (req, res) => {
    const l0 = await myLoan(req.user.id, req.params.code);
    if (l0.status !== 'active') throw bad('LOAN_NOT_ACTIVE', 'Khoản vay chưa giải ngân hoặc đã tất toán');
    pin.consume(req.user, req.body.pinToken);
    const l = await db.tx(async (c) => payPeriod(c, await myLoan(req.user.id, req.params.code, c, true)));
    res.json(loanJson(l, true));
}));

// POST /loans/:code/settle — tất toán trước hạn (cần PIN): trả toàn bộ dư nợ gốc còn lại + phí 1% trên số đó, không
// phải trả lãi các kỳ chưa tới. Phí được cộng vào cột paid_interest để báo cáo thu lãi / phí tính được
router.post('/:code/settle', wrap(async (req, res) => {
    const l0 = await myLoan(req.user.id, req.params.code);
    if (l0.status !== 'active') throw bad('LOAN_NOT_ACTIVE', 'Khoản vay chưa giải ngân hoặc đã tất toán');
    pin.consume(req.user, req.body.pinToken);
    const l = await db.tx(async (c) => {
        const loan = await myLoan(req.user.id, req.params.code, c, true);
        const remaining = loan.amount - loan.paid_principal;
        const fee = Math.round(remaining * PREPAY_FEE);
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [loan.user_id])).rows[0].id);
        if (acc.balance < remaining + fee) {
            throw bad('INSUFFICIENT_BALANCE', `Cần ${money(remaining + fee)} VND để tất toán (gồm phí trả trước ${money(fee)} VND)`, { balance: acc.balance });
        }
        const tx = await ledger.post(c, acc, {
            code: txCode('LN'), direction: 'out', amount: remaining + fee, type: 'loan', channel: 'system',
            counterpartyName: 'BANKING APP - KHOAN VAY', note: `Tat toan khoan vay ${loan.code}`, category: 'Trả nợ'
        });
        await notify.balanceChange(c, loan.user_id, tx);
        const r = await c.query(`UPDATE loans SET status = 'closed', closed_at = now(), paid_principal = amount,
            paid_interest = paid_interest + $2, paid_periods = months WHERE id = $1 RETURNING *`, [loan.id, fee]);
        await notify.add(c, loan.user_id, { type: 'system', icon: 'shield', title: 'Đã tất toán khoản vay',
            body: `Khoản vay ${loan.code} đã tất toán trước hạn.` });
        return r.rows[0];
    });
    res.json(loanJson(l, true));
}));

// PATCH /loans/:code — bật/tắt tự động trích nợ
router.patch('/:code', wrap(async (req, res) => {
    const l = await myLoan(req.user.id, req.params.code);
    if (typeof req.body.autoDebit !== 'boolean') throw bad('NOTHING_TO_UPDATE', 'Không có thay đổi');
    const r = await db.query('UPDATE loans SET auto_debit = $2 WHERE id = $1 RETURNING *', [l.id, req.body.autoDebit]);
    res.json(loanJson(r.rows[0], true));
}));

// POST /loans/:code/cancel — huỷ hồ sơ đang chờ duyệt
router.post('/:code/cancel', wrap(async (req, res) => {
    const l = await myLoan(req.user.id, req.params.code);
    if (l.status !== 'pending') throw bad('CANNOT_CANCEL', 'Chỉ huỷ được hồ sơ đang chờ duyệt');
    const r = await db.query(`UPDATE loans SET status = 'cancelled' WHERE id = $1 RETURNING *`, [l.id]);
    res.json(loanJson(r.rows[0]));
}));

/**
 * Giải ngân: cộng tiền vay vào tài khoản khách (qua sổ cái), chuyển khoản vay sang active và chốt ngày kỳ đầu (ngày
 * 15 tháng sau). Chỉ được gọi từ luồng duyệt 2 lớp của web nội bộ (admin/approvals.js), trong transaction của bên đó.
 * Khoá dòng hồ sơ và kiểm tra còn pending để không giải ngân 2 lần.
 */
async function disburse(c, loanId, staff) {
    const l = (await c.query('SELECT * FROM loans WHERE id = $1 FOR UPDATE', [loanId])).rows[0];
    if (!l) throw notFound('Không tìm thấy hồ sơ vay');
    if (l.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ không ở trạng thái chờ duyệt');
    const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [l.user_id])).rows[0].id);
    const tx = await ledger.post(c, acc, {
        code: txCode('LN'), direction: 'in', amount: l.amount, type: 'loan', channel: 'system',
        counterpartyName: 'BANKING APP - GIAI NGAN', note: `Giai ngan khoan vay ${l.code}`, category: 'Thu nhập'
    });
    await notify.balanceChange(c, l.user_id, tx);
    const r = await c.query(`UPDATE loans SET status = 'active', disbursed_at = now(), first_due = $2, reviewed_by = $3,
        reviewed_at = now() WHERE id = $1 RETURNING *`, [l.id, calc.firstDue(), staff.id]);
    const first = summary(r.rows[0]).rows[0];
    await notify.add(c, l.user_id, { type: 'system', icon: 'gift', title: 'Khoản vay đã được giải ngân',
        body: `${money(l.amount)} VND đã vào tài khoản. Kỳ trả đầu tiên ${first.dueDate.split('-').reverse().join('/')}: ${money(first.total)} VND.` });
    return r.rows[0];
}

/**
 * Chạy mỗi giờ: tự trích nợ các kỳ đã đến hạn của những khoản vay bật tự động trích nợ. Mỗi khoản 1 transaction
 * riêng.
 * Không đủ tiền thì nhắc khách (tối đa 1 lần mỗi ngày, kiểm tra bằng cách tìm thông báo cùng tiêu đề trong 24 giờ
 * qua) và lần chạy sau thử lại; trong lúc đó kỳ nợ bắt đầu bị tính lãi phạt theo ngày.
 */
async function autoDebitDue() {
    const today = todayVN();
    const due = await db.query(`SELECT * FROM loans WHERE status = 'active' AND auto_debit = true`);
    let paid = 0;
    for (const l of due.rows) {
        const s = summary(l);
        if (!s.next || s.next.dueDate > today) continue;
        try {
            await db.tx(async (c) => payPeriod(c, (await c.query('SELECT * FROM loans WHERE id = $1 FOR UPDATE', [l.id])).rows[0], { auto: true }));
            paid++;
        } catch (e) {
            if (e.code === 'INSUFFICIENT_BALANCE') {
                const already = await db.query(`SELECT 1 FROM notifications WHERE user_id = $1 AND title = 'Nhắc trả nợ khoản vay'
                    AND created_at > now() - interval '1 day'`, [l.user_id]);
                if (!already.rows.length) {
                    await notify.add(db, l.user_id, { type: 'system', icon: 'alert', title: 'Nhắc trả nợ khoản vay',
                        body: `Kỳ ${s.next.index} khoản vay ${l.code} (${money(s.next.total)} VND) đã đến hạn nhưng số dư không đủ để tự trích nợ.` });
                }
            } else {
                console.error('Tự trích nợ lỗi', l.code, e.message);
            }
        }
    }
    return paid;
}

/**
 * Chạy mỗi giờ: nhắc nợ. Trước hạn 3 ngày nhắc 1 lần; đã quá hạn thì mỗi tuần nhắc 1 lần.
 * Chống nhắc trùng bằng cột reminded_for: lưu 1 "khoá" mô tả lần nhắc gần nhất, dạng "<số kỳ đã trả>:pre" hoặc "<số
 * kỳ đã trả>:late:<tuần quá hạn thứ mấy>". Khoá của lần này trùng khoá đã lưu thì bỏ qua. Trả xong 1 kỳ thì số kỳ đổi
 * → khoá đổi → kỳ sau lại được nhắc.
 */
async function remindDue() {
    const today = todayVN();
    const rows = (await db.query(`SELECT * FROM loans WHERE status = 'active'`)).rows;
    let sent = 0;
    for (const l of rows) {
        const s = summary(l);
        if (!s.next) continue;
        const daysLeft = Math.round((Date.parse(s.next.dueDate) - Date.parse(today)) / 86400000);
        let key = null, title, body;
        const due = s.next.dueDate.split('-').reverse().join('/');
        if (s.overdueDays > 0) {
            key = `${l.paid_periods}:late:${Math.floor(s.overdueDays / 7)}`;
            title = 'Khoản vay đã quá hạn';
            body = `Kỳ ${s.next.index} khoản vay ${l.code} quá hạn ${s.overdueDays} ngày. Số tiền cần trả ${money(s.next.total + s.lateFee)} VND`
                + (s.lateFee ? ` (gồm lãi phạt ${money(s.lateFee)} VND)` : '') + '. Vui lòng thanh toán để tránh phát sinh thêm lãi phạt.';
        } else if (daysLeft <= 3) {
            key = `${l.paid_periods}:pre`;
            title = 'Sắp đến hạn trả nợ';
            body = `Kỳ ${s.next.index} khoản vay ${l.code} đến hạn ngày ${due}: ${money(s.next.total)} VND.`
                + (l.auto_debit ? ' Hệ thống sẽ tự trích nợ, vui lòng để đủ số dư.' : '');
        }
        if (!key || l.reminded_for === key) continue;
        await db.tx(async (c) => {
            await c.query('UPDATE loans SET reminded_for = $2 WHERE id = $1', [l.id, key]);
            await notify.add(c, l.user_id, { type: 'system', icon: s.overdueDays > 0 ? 'alert' : 'info', title, body });
        });
        sent++;
    }
    return sent;
}

module.exports = { router, scoreFor, remindDue, loanJson, disburse, autoDebitDue, summary };
