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

function maturity(s) {
    const d = new Date(s.opened_at);
    d.setMonth(d.getMonth() + s.months);
    return d;
}

/** Số tiền nhận khi tất toán: đến hạn hưởng đủ lãi, trước hạn hưởng 0,1%/năm theo số ngày gửi. */
function payoutOf(s, now = new Date()) {
    const end = maturity(s);
    if (now >= end) return s.amount + Math.round(s.amount * s.rate / 100 * s.months / 12);
    const days = Math.floor((now - new Date(s.opened_at)) / 86400000);
    return s.amount + Math.round(s.amount * DEMAND_RATE / 100 * days / 365);
}

const json = (s) => ({
    code: s.code, months: s.months, rate: s.rate, amount: s.amount,
    monthlyInterest: s.monthly_interest, autoRenew: s.auto_renew, status: s.status,
    openedAt: s.opened_at, maturityAt: maturity(s), closedAt: s.closed_at,
    expectedInterest: Math.round(s.amount * s.rate / 100 * s.months / 12),
    payoutNow: s.status === 'open' ? payoutOf(s) : s.payout
});

router.get('/rates', (req, res) => res.json({ terms: TERMS, minAmount: MIN_AMOUNT, demandRate: DEMAND_RATE }));

router.get('/', wrap(async (req, res) => {
    const r = await db.query("SELECT * FROM savings WHERE user_id = $1 AND status = 'open' ORDER BY opened_at DESC", [req.user.id]);
    res.json(r.rows.map(json));
}));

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

module.exports = { router };
