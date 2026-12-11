/**
 * API /savings: biểu lãi suất, danh sách sổ, mở sổ, tất toán. Kèm hàm chạy nền processDue() (server.js gọi mỗi giờ)
 * để trả lãi hằng tháng và xử lý đáo hạn.
 * Tiền gửi tiết kiệm rời khỏi tài khoản thanh toán (ghi sổ cái 1 dòng tiền ra) và nằm ở cột amount của bảng savings;
 * tất toán / đáo hạn thì ghi 1 dòng tiền vào. Không tính vào hạn mức ngày vì tiền vẫn ở trong ngân hàng.
 * Lãi tính đơn giản: lãi cả kỳ = gốc × lãi suất năm × số tháng / 12.
 */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const ledger = require('../services/ledger');
const notify = require('../services/notify');
const { txCode, money } = require('../utils/format');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

// Biểu lãi suất tiết kiệm online (%/năm)
const TERMS = [
    { months: 1, rate: 3.0 },
    { months: 3, rate: 4.5 },
    { months: 6, rate: 5.2 },
    { months: 12, rate: 5.8 }
];
const MIN_AMOUNT = 1000000;
const DEMAND_RATE = 0.1;  // rút trước hạn chỉ hưởng lãi không kỳ hạn

/** Cộng n tháng vào 1 mốc thời gian. */
function addMonths(date, n) {
    const d = new Date(date);
    d.setMonth(d.getMonth() + n);
    return d;
}

/** Ngày đáo hạn = ngày mở (hoặc ngày tái tục gần nhất) + kỳ hạn. */
function maturity(s) {
    return addMonths(s.opened_at, s.months);
}

/** Lãi cả kỳ nếu giữ đến hạn. */
const fullInterest = (s) => Math.round(s.amount * s.rate / 100 * s.months / 12);
/** Lãi 1 tháng của sổ lĩnh lãi hằng tháng. */
const monthInterest = (s) => Math.round(s.amount * s.rate / 100 / 12);

/**
 * Số tiền nhận khi tất toán: đến hạn hưởng đủ lãi, trước hạn hưởng 0,1%/năm theo số ngày gửi.
 * Sổ lĩnh lãi hằng tháng: phần lãi đã trả trước đó bị trừ lại (rút trước hạn chỉ được hưởng lãi không kỳ hạn).
 */
function payoutOf(s, now = new Date()) {
    const end = maturity(s);
    if (now >= end) return s.amount + fullInterest(s) - s.interest_paid;
    const days = Math.floor((now - new Date(s.opened_at)) / 86400000);
    return Math.max(0, s.amount + Math.round(s.amount * DEMAND_RATE / 100 * days / 365) - s.interest_paid);
}

/**
 * Đổi dòng savings sang JSON. payoutNow = nếu tất toán ngay bây giờ thì nhận bao nhiêu (app chỉ hiển thị con số này,
 * không tự tính).
 */
const json = (s) => ({
    code: s.code, months: s.months, rate: s.rate, amount: s.amount,
    monthlyInterest: s.monthly_interest, autoRenew: s.auto_renew, status: s.status,
    openedAt: s.opened_at, maturityAt: maturity(s), closedAt: s.closed_at,
    expectedInterest: fullInterest(s), monthsPaid: s.months_paid, interestPaid: s.interest_paid, renewals: s.renewals,
    payoutNow: s.status === 'open' ? payoutOf(s) : s.payout
});

// GET /savings/rates — biểu lãi suất, mức gửi tối thiểu, lãi không kỳ hạn
router.get('/rates', (req, res) => res.json({ terms: TERMS, minAmount: MIN_AMOUNT, demandRate: DEMAND_RATE }));

// GET /savings — các sổ đang mở của mình
router.get('/', wrap(async (req, res) => {
    const r = await db.query("SELECT * FROM savings WHERE user_id = $1 AND status = 'open' ORDER BY opened_at DESC", [req.user.id]);
    res.json(r.rows.map(json));
}));

// POST /savings — mở sổ. body: months, amount, monthlyInterest, autoRenew (mặc định có tái tục), pinToken. Trừ tiền
// và tạo sổ trong cùng 1 transaction
router.post('/', wrap(async (req, res) => {
    const u = req.user;
    const term = TERMS.find((t) => t.months === Number(req.body.months));
    if (!term) throw bad('INVALID_TERM', 'Kỳ hạn không hợp lệ');
    const amount = v.amount(req.body.amount);
    if (amount < MIN_AMOUNT) throw bad('AMOUNT_TOO_SMALL', `Số tiền gửi tối thiểu ${money(MIN_AMOUNT)} VND`);
    pin.consume(u, req.body.pinToken);

    const result = await db.tx(async (c) => {
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        if (acc.balance < amount) {
            throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
        }
        const code = 'TK-' + String(crypto.randomInt(1000, 10000));
        const s = (await c.query(
            `INSERT INTO savings (code, user_id, months, rate, amount, monthly_interest, auto_renew)
             VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING *`,
            [code, u.id, term.months, term.rate, amount, !!req.body.monthlyInterest, req.body.autoRenew !== false])).rows[0];
        const tx = await ledger.post(c, acc, {
            code: txCode('TK'), direction: 'out', amount, type: 'savings', channel: 'system',
            counterpartyName: `SỔ TIẾT KIỆM ${code}`, counterpartyAccount: code,
            note: `Mo so tiet kiem ${term.months} thang`, category: 'Tiết kiệm'
        });
        await notify.balanceChange(c, u.id, tx);
        return { s, tx, balance: acc.balance };
    });
    res.status(201).json({ savings: json(result.s), transaction: ledger.toJson(result.tx), balance: result.balance });
}));

// POST /savings/:code/close — tất toán (thường là trước hạn), cần pinToken. Khoá dòng sổ rồi kiểm tra lại trạng thái
// bên trong transaction, phòng bấm 2 lần hoặc job đáo hạn vừa đóng sổ xong
router.post('/:code/close', wrap(async (req, res) => {
    const u = req.user;
    const found = await db.query("SELECT 1 FROM savings WHERE code = $1 AND user_id = $2 AND status = 'open'",
        [req.params.code, u.id]);
    if (!found.rows.length) throw notFound('Không tìm thấy sổ tiết kiệm');
    pin.consume(u, req.body.pinToken);

    const result = await db.tx(async (c) => {
        const s = (await c.query('SELECT * FROM savings WHERE code = $1 FOR UPDATE', [req.params.code])).rows[0];
        if (s.status !== 'open') throw bad('SAVINGS_CLOSED', 'Sổ đã được tất toán');
        const payout = payoutOf(s);
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        const closed = (await c.query(
            "UPDATE savings SET status = 'closed', closed_at = now(), payout = $1 WHERE id = $2 RETURNING *",
            [payout, s.id])).rows[0];
        const tx = await ledger.post(c, acc, {
            code: txCode('TK'), direction: 'in', amount: payout, type: 'savings', channel: 'system',
            counterpartyName: `SỔ TIẾT KIỆM ${s.code}`, counterpartyAccount: s.code,
            note: `Tat toan so tiet kiem ${s.code}`, category: 'Tiết kiệm'
        });
        await notify.balanceChange(c, u.id, tx);
        return { s: closed, tx, balance: acc.balance };
    });
    res.json({ savings: json(result.s), transaction: ledger.toJson(result.tx), balance: result.balance });
}));

/**
 * Cộng tiền từ sổ tiết kiệm (lãi tháng, tiền đáo hạn) vào tài khoản thanh toán của chủ sổ, kênh 'auto', kèm thông báo
 * biến động số dư.
 */
async function credit(c, s, amount, note, category) {
    const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [s.user_id])).rows[0].id);
    const tx = await ledger.post(c, acc, {
        code: txCode('TK'), direction: 'in', amount, type: 'savings', channel: 'auto',
        counterpartyName: `SỔ TIẾT KIỆM ${s.code}`, counterpartyAccount: s.code, note, category
    });
    await notify.balanceChange(c, s.user_id, tx);
    return tx;
}

/**
 * Chạy định kỳ cho từng sổ đang mở, mỗi sổ 1 transaction và khoá dòng sổ:
 *  - sổ lĩnh lãi hằng tháng: tròn tháng nào trả lãi tháng đó vào tài khoản thanh toán;
 *  - đến ngày đáo hạn: sổ tự tái tục thì nhập lãi vào gốc và mở kỳ mới theo lãi suất hiện hành, sổ không tái tục thì
 * trả cả gốc lẫn lãi về tài khoản và đóng sổ.
 * Vòng for bên trong để làm BÙ nhiều việc trong 1 lần chạy: server nghỉ 3 tháng thì lần chạy này trả đủ 3 tháng lãi,
 * có khi tái tục luôn mấy kỳ. Mỗi vòng chỉ làm đúng 1 việc rồi đọc lại trạng thái sổ; biến guard giới hạn 36 vòng
 * phòng lặp vô hạn nếu dữ liệu bất thường.
 * Tham số now để bộ kiểm thử giả lập "thời gian trôi" mà không phải sửa ngày trong CSDL. Trả về số việc đã làm.
 */
async function processDue(now = new Date()) {
    const open = await db.query("SELECT id FROM savings WHERE status = 'open' ORDER BY id");
    const out = { interest: 0, renewed: 0, closed: 0 };
    for (const row of open.rows) {
        await db.tx(async (c) => {
            let s = (await c.query('SELECT * FROM savings WHERE id = $1 FOR UPDATE', [row.id])).rows[0];
            for (let guard = 0; guard < 36 && s.status === 'open'; guard++) {
                if (s.monthly_interest && s.months_paid < s.months && addMonths(s.opened_at, s.months_paid + 1) <= now) {
                    // tháng cuối trả phần lãi còn lại để tổng đúng bằng lãi cả kỳ (tránh lệch do làm tròn)
                    const last = s.months_paid + 1 === s.months;
                    const amount = last ? fullInterest(s) - s.interest_paid : monthInterest(s);
                    if (amount > 0) await credit(c, s, amount, `Lai thang ${s.months_paid + 1}/${s.months} so tiet kiem ${s.code}`, 'Thu nhập');
                    s = (await c.query('UPDATE savings SET months_paid = months_paid + 1, interest_paid = interest_paid + $2 WHERE id = $1 RETURNING *',
                        [s.id, Math.max(0, amount)])).rows[0];
                    out.interest++;
                    continue;
                }
                const end = maturity(s);
                if (end > now) break;
                const interest = fullInterest(s) - s.interest_paid;
                if (!s.auto_renew) {
                    const payout = s.amount + interest;
                    await credit(c, s, payout, `Dao han so tiet kiem ${s.code}`, 'Tiết kiệm');
                    s = (await c.query("UPDATE savings SET status = 'closed', closed_at = now(), payout = $2 WHERE id = $1 RETURNING *", [s.id, payout])).rows[0];
                    await notify.add(c, s.user_id, {
                        type: 'system', icon: 'gift', title: 'Sổ tiết kiệm đã đáo hạn',
                        body: `Sổ ${s.code} đáo hạn: ${money(payout)} VND (gốc + lãi) đã về tài khoản thanh toán.`
                    });
                    out.closed++;
                    break;
                }
                const term = TERMS.find((t) => t.months === s.months);
                const rate = term ? term.rate : s.rate;
                const principal = s.amount + interest;
                s = (await c.query(
                    `UPDATE savings SET amount = $2, rate = $3, opened_at = $4, months_paid = 0, interest_paid = 0, renewals = renewals + 1
                     WHERE id = $1 RETURNING *`, [s.id, principal, rate, end])).rows[0];
                await notify.add(c, s.user_id, {
                    type: 'system', icon: 'gift', title: 'Sổ tiết kiệm đã tái tục',
                    body: `Sổ ${s.code} đáo hạn và tự tái tục ${s.months} tháng: lãi ${money(interest)} VND đã nhập gốc, gốc mới ${money(principal)} VND, lãi suất ${rate}%/năm.`
                });
                out.renewed++;
            }
        });
    }
    return out;
}

module.exports = { router, processDue, TERMS };
