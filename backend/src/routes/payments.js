const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const ledger = require('../services/ledger');
const notify = require('../services/notify');
const { txCode, money } = require('../utils/format');
const { bad, notFound, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const SERVICES = { electric: 'Tiền điện', water: 'Tiền nước', internet: 'Cước Internet', tv: 'Cước truyền hình' };

const billJson = (b) => ({
    id: b.id, service: b.service, serviceName: SERVICES[b.service], provider: b.provider,
    customerCode: b.customer_code, holderName: b.holder_name, address: b.address, period: b.period,
    usageLabel: b.usage_label, usage: b.usage, dueDate: b.due_date, amount: b.amount,
    paid: !!b.paid_tx_id, paidAt: b.paid_at
});

// ---------- Hoá đơn ----------

/** GET /payments/bills?service=electric — hoá đơn đứng tên mình (để điền sẵn mã khách hàng). */
router.get('/bills', wrap(async (req, res) => {
    const params = [req.user.id];
    let where = 'owner_user_id = $1';
    if (SERVICES[req.query.service]) {
        params.push(req.query.service);
        where += ' AND service = $2';
    }
    const r = await db.query(`SELECT * FROM bills WHERE ${where} ORDER BY paid_tx_id IS NOT NULL, due_date DESC`, params);
    res.json(r.rows.map(billJson));
}));

/** GET /payments/bills/lookup?service=electric&customerCode=PE0400123456 — tra hoá đơn mới nhất của mã khách hàng. */
router.get('/bills/lookup', wrap(async (req, res) => {
    const service = req.query.service;
    if (!SERVICES[service]) throw bad('INVALID_SERVICE', 'Loại hoá đơn không hợp lệ');
    const code = v.str(req.query.customerCode).toUpperCase();
    if (code.length < 6) throw bad('INVALID_CODE', 'Mã khách hàng không hợp lệ');
    const r = await db.query(
        `SELECT * FROM bills WHERE service = $1 AND customer_code = $2
         ORDER BY paid_tx_id IS NOT NULL, due_date DESC LIMIT 1`, [service, code]);
    if (!r.rows.length) throw notFound('Không tìm thấy hoá đơn của mã khách hàng này');
    res.json(billJson(r.rows[0]));
}));

router.post('/bills/:id/pay', wrap(async (req, res) => {
    const u = req.user;
    const id = parseInt(req.params.id, 10) || 0;
    const exists = await db.query('SELECT 1 FROM bills WHERE id = $1', [id]);
    if (!exists.rows.length) throw notFound('Không tìm thấy hoá đơn');
    pin.consume(u, req.body.pinToken);

    const result = await db.tx(async (c) => {
        const bill = (await c.query('SELECT * FROM bills WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (bill.paid_tx_id) throw conflict('BILL_PAID', 'Hoá đơn này đã được thanh toán');
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        if (acc.balance < bill.amount) {
            throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
        }
        const tx = await ledger.post(c, acc, {
            code: txCode('BL'), direction: 'out', amount: bill.amount, type: 'bill', channel: 'system',
            counterpartyName: bill.provider, counterpartyAccount: bill.customer_code,
            note: `${SERVICES[bill.service]} ${bill.period.toLowerCase()} - ${bill.customer_code}`, category: 'Hoá đơn'
        });
        const paid = (await c.query('UPDATE bills SET paid_tx_id = $1, paid_at = now() WHERE id = $2 RETURNING *',
            [tx.id, bill.id])).rows[0];
        await notify.balanceChange(c, u.id, tx);
        return { tx, bill: paid, balance: acc.balance };
    });
    res.status(201).json({ transaction: ledger.toJson(result.tx), bill: billJson(result.bill), balance: result.balance });
}));

// ---------- Nạp tiền điện thoại ----------

const AMOUNTS = [10000, 20000, 50000, 100000, 200000, 500000];
const DISCOUNT = 0.02;

function carrierOf(phone) {
    const p = phone.slice(0, 3);
    if (['086', '096', '097', '098', '032', '033', '034', '035', '036', '037', '038', '039'].includes(p)) return 'Viettel';
    if (['088', '091', '094', '081', '082', '083', '084', '085'].includes(p)) return 'VinaPhone';
    if (['089', '090', '093', '070', '076', '077', '078', '079'].includes(p)) return 'MobiFone';
    if (['092', '052', '056', '058'].includes(p)) return 'Vietnamobile';
    return null;
}

router.get('/topup/recent', wrap(async (req, res) => {
    const r = await db.query(
        `SELECT counterparty_account AS phone, MAX(t.id) AS last_id FROM transactions t
         JOIN accounts a ON a.id = t.account_id WHERE a.user_id = $1 AND t.type = 'topup'
         GROUP BY 1 ORDER BY last_id DESC LIMIT 5`, [req.user.id]);
    res.json(r.rows.map((x) => ({ phone: x.phone, carrier: carrierOf(x.phone) })));
}));

router.post('/topup', wrap(async (req, res) => {
    const u = req.user;
    const phone = v.phone(req.body.phone);
    const value = Number(req.body.amount);
    if (!AMOUNTS.includes(value)) throw bad('INVALID_AMOUNT', 'Mệnh giá không hợp lệ');
    const carrier = carrierOf(phone);
    if (!carrier) throw bad('UNKNOWN_CARRIER', 'Không nhận diện được nhà mạng của số này');
    const price = Math.round(value * (1 - DISCOUNT));
    pin.consume(u, req.body.pinToken);

    const result = await db.tx(async (c) => {
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        if (acc.balance < price) {
            throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
        }
        const tx = await ledger.post(c, acc, {
            code: txCode('TU'), direction: 'out', amount: price, type: 'topup', channel: 'system',
            counterpartyName: carrier, counterpartyAccount: phone,
            note: `Nap DT ${phone} menh gia ${money(value)}`, category: 'Nạp ĐT'
        });
        await notify.balanceChange(c, u.id, tx);
        return { tx, balance: acc.balance };
    });
    res.status(201).json({
        transaction: ledger.toJson(result.tx), balance: result.balance,
        phone, carrier, faceValue: value, price, discount: value - price
    });
}));

module.exports = { router, carrierOf };
