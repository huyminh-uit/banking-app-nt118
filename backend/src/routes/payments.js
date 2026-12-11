/**
 * API /payments: hoá đơn (điện, nước, internet, TV), tự động thanh toán hoá đơn, nạp tiền điện thoại. Cả hoá đơn lẫn
 * nạp điện thoại đều trả được bằng 2 nguồn: tài khoản thanh toán (ghi sổ cái) hoặc thẻ tín dụng (ghi nợ thẻ qua
 * services/credit.js).
 * Hoá đơn là dữ liệu mô phỏng trong bảng bills: không nối với nhà cung cấp thật, job issueNewBills() đóng vai nhà
 * cung cấp phát hành hoá đơn kỳ mới.
 * File này còn 2 hàm chạy nền do server.js gọi mỗi giờ: issueNewBills() rồi runAutopay().
 */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const ledger = require('../services/ledger');
const notify = require('../services/notify');
const limits = require('../services/limits');
const credit = require('../services/credit');
const cashback = require('../services/cashback');
const { txCode, money } = require('../utils/format');
const { bad, notFound, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const SERVICES = { electric: 'Tiền điện', water: 'Tiền nước', internet: 'Cước Internet', tv: 'Cước truyền hình' };

/** Đổi dòng bills sang JSON cho app. */
const billJson = (b) => ({
    id: b.id, service: b.service, serviceName: SERVICES[b.service], provider: b.provider,
    customerCode: b.customer_code, holderName: b.holder_name, address: b.address, period: b.period,
    usageLabel: b.usage_label, usage: b.usage, dueDate: b.due_date, amount: b.amount,
    paid: !!b.paid_at, paidAt: b.paid_at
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
    const r = await db.query(`SELECT * FROM bills WHERE ${where} ORDER BY paid_at IS NOT NULL, CASE WHEN paid_at IS NULL THEN due_date END, due_date DESC`, params);
    res.json(r.rows.map(billJson));
}));

/**
 * GET /payments/bills/lookup?service=electric&customerCode=PE0400123456 — tra hoá đơn của mã khách hàng.
 * Còn kỳ chưa trả thì trả về kỳ có hạn sớm nhất (kỳ quá hạn trước), trả hết rồi thì trả về kỳ mới nhất.
 */
router.get('/bills/lookup', wrap(async (req, res) => {
    const service = req.query.service;
    if (!SERVICES[service]) throw bad('INVALID_SERVICE', 'Loại hoá đơn không hợp lệ');
    const code = v.str(req.query.customerCode).toUpperCase();
    if (code.length < 6) throw bad('INVALID_CODE', 'Mã khách hàng không hợp lệ');
    const r = await db.query(
        `SELECT * FROM bills WHERE service = $1 AND customer_code = $2
         ORDER BY paid_at IS NOT NULL, CASE WHEN paid_at IS NULL THEN due_date END, due_date DESC LIMIT 1`, [service, code]);
    if (!r.rows.length) throw notFound('Không tìm thấy hoá đơn của mã khách hàng này');
    res.json(billJson(r.rows[0]));
}));

/**
 * Trừ tiền và gạch nợ 1 hoá đơn trong transaction c. Dùng chung cho cả khách tự bấm thanh toán lẫn hệ thống tự trích,
 * để 2 đường không bao giờ xử lý khác nhau.
 * Nguồn tiền: tài khoản thanh toán (mặc định) hoặc thẻ tín dụng (cardId). Trả bằng thẻ thì không có dòng nào trong sổ
 * tài khoản (tx = null), chỉ tăng dư nợ thẻ.
 * auto = true: hệ thống tự trích theo đăng ký của khách. Giao dịch ghi kênh 'auto' và không tính vào hạn mức ngày, vì
 * khách đã đồng ý trước và không nên để việc tự trích ăn mất hạn mức chuyển tiền của họ.
 * Nơi gọi phải khoá dòng hoá đơn (SELECT ... FOR UPDATE) trước, để 2 lần thanh toán cùng lúc không trả 1 hoá đơn 2
 * lần.
 */
async function settle(c, u, bill, { cardId = null, auto = false } = {}) {
    if (bill.paid_at) throw conflict('BILL_PAID', 'Hoá đơn này đã được thanh toán');
    const note = `${SERVICES[bill.service]} ${bill.period.toLowerCase()} - ${bill.customer_code}`;
    if (cardId) {
        const r = await credit.charge(c, u.id, cardId, bill.amount, { merchant: bill.provider, note });
        const paid = (await c.query('UPDATE bills SET paid_card_tx_id = $1, paid_at = now() WHERE id = $2 RETURNING *', [r.tx.id, bill.id])).rows[0];
        const reward = await cashback.reward(c, u.id, { kinds: ['bill', bill.service], amount: bill.amount, sourceRef: r.tx.code });
        return { tx: null, cardTx: r.tx, card: r.card, bill: paid, balance: null, reward };
    }
    const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
    if (acc.balance < bill.amount) {
        throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
    }
    if (!auto) await limits.check(c, u, acc.id, bill.amount);
    const tx = await ledger.post(c, acc, {
        code: txCode('BL'), direction: 'out', amount: bill.amount, type: 'bill', channel: auto ? 'auto' : 'system',
        counterpartyName: bill.provider, counterpartyAccount: bill.customer_code,
        note: (auto ? 'Tu dong thanh toan ' : '') + note, category: 'Hoá đơn'
    });
    const paid = (await c.query('UPDATE bills SET paid_tx_id = $1, paid_at = now() WHERE id = $2 RETURNING *', [tx.id, bill.id])).rows[0];
    await notify.balanceChange(c, u.id, tx);
    // Có chương trình ưu đãi đang chạy cho loại hoá đơn này thì hoàn tiền ngay vào chính tài khoản vừa trả
    const reward = await cashback.reward(c, u.id, { kinds: ['bill', bill.service], amount: bill.amount, sourceRef: tx.code, acc });
    return { tx, cardTx: null, card: null, bill: paid, balance: acc.balance, reward };
}

/** Khoản hoàn tiền ưu đãi của lần thanh toán này trả cho app; null nếu không có chương trình nào áp dụng. */
const rewardJson = (r) => r ? { amount: r.amount, code: r.code, title: r.title, txCode: r.transaction.code } : null;

/** Thông tin giao dịch thẻ tín dụng trả về cho app (khi nguồn tiền là thẻ). */
const cardPayJson = (r) => r.cardTx && {
    ...credit.txJson(r.cardTx), last4: r.card.number.slice(12), creditAvailable: Math.max(0, r.card.credit_limit - r.card.credit_used)
};

// POST /payments/bills/:id/pay — thanh toán 1 hoá đơn. body: pinToken, cardId (tuỳ chọn: trả bằng thẻ tín dụng thay
// vì tài khoản thanh toán). Kiểm tra hoá đơn tồn tại TRƯỚC khi tiêu pinToken, để gõ sai id không làm mất lượt PIN
router.post('/bills/:id/pay', wrap(async (req, res) => {
    const u = req.user;
    const id = parseInt(req.params.id, 10) || 0;
    const exists = await db.query('SELECT 1 FROM bills WHERE id = $1', [id]);
    if (!exists.rows.length) throw notFound('Không tìm thấy hoá đơn');
    pin.consume(u, req.body.pinToken);

    const result = await db.tx(async (c) => {
        const bill = (await c.query('SELECT * FROM bills WHERE id = $1 FOR UPDATE', [id])).rows[0];
        return settle(c, u, bill, { cardId: req.body.cardId || null });
    });
    res.status(201).json({
        transaction: result.tx ? ledger.toJson(result.tx) : null, cardTransaction: cardPayJson(result),
        bill: billJson(result.bill), balance: result.balance, reward: rewardJson(result.reward)
    });
}));

// ---------- Tự động thanh toán hoá đơn ----------

/** Đổi dòng bill_autopay sang JSON. lastResult: paid | insufficient | null (chưa chạy lần nào). */
const autopayJson = (a) => ({
    service: a.service, serviceName: SERVICES[a.service], customerCode: a.customer_code, enabled: a.enabled,
    lastResult: a.last_result, lastRunAt: a.last_run_at
});

// GET /payments/autopay — các mã khách hàng mình đã đăng ký tự động thanh toán
router.get('/autopay', wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM bill_autopay WHERE user_id = $1 ORDER BY id', [req.user.id]);
    res.json(r.rows.map(autopayJson));
}));

/** PUT /payments/autopay — bật / tắt tự động thanh toán cho 1 mã khách hàng. body: service, customerCode, enabled */
router.put('/autopay', wrap(async (req, res) => {
    const service = req.body.service;
    if (!SERVICES[service]) throw bad('INVALID_SERVICE', 'Loại hoá đơn không hợp lệ');
    const code = v.str(req.body.customerCode).toUpperCase();
    if (typeof req.body.enabled !== 'boolean') throw bad('INVALID_VALUE', 'Thiếu trạng thái bật / tắt');
    const bill = await db.query('SELECT provider FROM bills WHERE service = $1 AND customer_code = $2 LIMIT 1', [service, code]);
    if (!bill.rows.length) throw notFound('Không tìm thấy hoá đơn của mã khách hàng này');
    const r = await db.query(
        `INSERT INTO bill_autopay (user_id, service, customer_code, enabled) VALUES ($1, $2, $3, $4)
         ON CONFLICT (user_id, service, customer_code) DO UPDATE SET enabled = EXCLUDED.enabled RETURNING *`,
        [req.user.id, service, code, req.body.enabled]);
    await notify.add(db, req.user.id, {
        type: 'system', icon: 'bill', title: req.body.enabled ? 'Đã bật tự động thanh toán' : 'Đã tắt tự động thanh toán',
        body: req.body.enabled
            ? `${SERVICES[service]} ${bill.rows[0].provider} (mã ${code}) sẽ được tự động trích từ tài khoản khi có hoá đơn mới.`
            : `Đã ngừng tự động thanh toán ${SERVICES[service].toLowerCase()} mã ${code}.`
    });
    res.json(autopayJson(r.rows[0]));
}));

/**
 * Chạy định kỳ: trích tiền các hoá đơn chưa trả của những mã khách hàng đã đăng ký tự động thanh toán.
 * Mỗi hoá đơn 1 transaction riêng, nên 1 hoá đơn lỗi không kéo các hoá đơn khác ROLLBACK theo.
 * Thiếu tiền thì không coi là lỗi hệ thống: ghi nhận 'insufficient' rồi lần chạy sau thử lại. Chỉ báo khách 1 lần cho
 * mỗi hoá đơn (nhờ so last_bill_id + last_result), không thì mỗi giờ khách nhận 1 thông báo.
 */
async function runAutopay() {
    const list = await db.query(
        `SELECT p.id AS autopay_id, p.user_id, p.last_bill_id, p.last_result, b.id AS bill_id
         FROM bill_autopay p JOIN bills b ON b.service = p.service AND b.customer_code = p.customer_code AND b.paid_at IS NULL
         JOIN users u ON u.id = p.user_id AND u.status = 'active'
         WHERE p.enabled ORDER BY b.due_date`);
    const out = { paid: 0, failed: 0 };
    for (const row of list.rows) {
        try {
            await db.tx(async (c) => {
                const bill = (await c.query('SELECT * FROM bills WHERE id = $1 FOR UPDATE', [row.bill_id])).rows[0];
                if (bill.paid_at) return;
                const u = (await c.query('SELECT * FROM users WHERE id = $1', [row.user_id])).rows[0];
                await settle(c, u, bill, { auto: true });
                await c.query(`UPDATE bill_autopay SET last_bill_id = $2, last_result = 'paid', last_run_at = now() WHERE id = $1`, [row.autopay_id, bill.id]);
            });
            out.paid++;
        } catch (e) {
            if (e.code !== 'INSUFFICIENT_BALANCE') throw e;
            out.failed++;
            const first = !(row.last_bill_id === row.bill_id && row.last_result === 'insufficient');
            await db.query(`UPDATE bill_autopay SET last_bill_id = $2, last_result = 'insufficient', last_run_at = now() WHERE id = $1`, [row.autopay_id, row.bill_id]);
            if (first) {
                const b = (await db.query('SELECT * FROM bills WHERE id = $1', [row.bill_id])).rows[0];
                await notify.add(db, row.user_id, {
                    type: 'system', icon: 'alert', title: 'Tự động thanh toán chưa thành công',
                    body: `Số dư không đủ để trả ${SERVICES[b.service].toLowerCase()} ${b.period.toLowerCase()} (${money(b.amount)} VND). Hệ thống sẽ thử lại khi tài khoản đủ tiền.`
                });
            }
        }
    }
    return out;
}

/** "Tháng 10/2026" -> "Tháng 11/2026" */
function nextPeriod(period) {
    const m = /(\d{1,2})\/(\d{4})/.exec(period);
    if (!m) return null;
    const month = Number(m[1]) === 12 ? 1 : Number(m[1]) + 1;
    const year = Number(m[1]) === 12 ? Number(m[2]) + 1 : Number(m[2]);
    return `Tháng ${month}/${year}`;
}

/** Cộng 1 tháng cho ngày dạng YYYY-MM-DD, giữ nguyên ngày trong tháng (tối đa ngày 28 để tháng nào cũng có). */
function nextMonthDay(day) {
    const [y, m, d] = day.split('-').map(Number);
    const ny = m === 12 ? y + 1 : y;
    const nm = m === 12 ? 1 : m + 1;
    return `${ny}-${String(nm).padStart(2, '0')}-${String(Math.min(d, 28)).padStart(2, '0')}`;
}

/**
 * Giả lập việc nhà cung cấp đẩy hoá đơn kỳ mới sang ngân hàng: mỗi mã khách hàng có thêm hoá đơn kỳ kế tiếp
 * khi còn 15 ngày nữa là tới hạn thanh toán của kỳ đó. Điện / nước dao động theo chỉ số, cước thuê bao giữ nguyên.
 */
async function issueNewBills(now = new Date()) {
    const horizon = credit.vnDay(new Date(now.getTime() + 15 * 86400000));
    const latest = await db.query(`SELECT DISTINCT ON (service, customer_code) * FROM bills ORDER BY service, customer_code, due_date DESC`);
    let made = 0;
    for (const b of latest.rows) {
        const period = nextPeriod(b.period);
        const due = nextMonthDay(b.due_date);
        if (!period || due > horizon) continue;
        let usage = b.usage;
        let amount = b.amount;
        const m = /^(\d+)\s*(.+)$/.exec(b.usage);
        if (m && ['electric', 'water'].includes(b.service)) {
            const factor = 0.9 + crypto.randomInt(0, 26) / 100;   // 0,90 – 1,15
            const qty = Math.max(1, Math.round(Number(m[1]) * factor));
            usage = `${qty} ${m[2]}`;
            amount = Math.max(10000, Math.round(b.amount * qty / Number(m[1]) / 1000) * 1000);
        }
        const r = await db.query(
            `INSERT INTO bills (service, provider, customer_code, owner_user_id, holder_name, address, period, usage_label, usage, due_date, amount)
             VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) ON CONFLICT (service, customer_code, period) DO NOTHING RETURNING id`,
            [b.service, b.provider, b.customer_code, b.owner_user_id, b.holder_name, b.address, period, b.usage_label, usage, due, amount]);
        if (!r.rows.length) continue;
        made++;
        if (b.owner_user_id) {
            await notify.add(db, b.owner_user_id, {
                type: 'system', icon: 'bill', title: `Hoá đơn ${SERVICES[b.service].toLowerCase()} mới`,
                body: `${b.provider} ${period.toLowerCase()}: ${money(amount)} VND, hạn thanh toán ${due.split('-').reverse().join('/')}.`
            });
        }
    }
    return made;
}

// ---------- Nạp tiền điện thoại ----------

const AMOUNTS = [10000, 20000, 50000, 100000, 200000, 500000];
const DISCOUNT = 0.02;

/**
 * Nhà mạng theo 3 số đầu, null nếu không nhận ra. Danh sách đầu số phải giữ giống bên app (TopUpActivity.carrierOf).
 */
function carrierOf(phone) {
    const p = phone.slice(0, 3);
    if (['086', '096', '097', '098', '032', '033', '034', '035', '036', '037', '038', '039'].includes(p)) return 'Viettel';
    if (['088', '091', '094', '081', '082', '083', '084', '085'].includes(p)) return 'VinaPhone';
    if (['089', '090', '093', '070', '076', '077', '078', '079'].includes(p)) return 'MobiFone';
    if (['092', '052', '056', '058'].includes(p)) return 'Vietnamobile';
    return null;
}

// GET /payments/topup/recent — 5 số điện thoại nạp gần nhất, rút từ lịch sử giao dịch chứ không có bảng riêng
router.get('/topup/recent', wrap(async (req, res) => {
    const r = await db.query(
        `SELECT counterparty_account AS phone, MAX(t.id) AS last_id FROM transactions t
         JOIN accounts a ON a.id = t.account_id WHERE a.user_id = $1 AND t.type = 'topup'
         GROUP BY 1 ORDER BY last_id DESC LIMIT 5`, [req.user.id]);
    res.json(r.rows.map((x) => ({ phone: x.phone, carrier: carrierOf(x.phone) })));
}));

// POST /payments/topup — nạp tiền điện thoại. body: phone, amount (MỆNH GIÁ, phải nằm trong 6 mức cho phép),
// pinToken, cardId (tuỳ chọn). Số tiền thực trừ = mệnh giá trừ chiết khấu 2%, do server tự tính chứ không nhận từ
// app. Việc nạp vào thuê bao là mô phỏng: chỉ trừ tiền và ghi giao dịch
router.post('/topup', wrap(async (req, res) => {
    const u = req.user;
    const phone = v.phone(req.body.phone);
    const value = Number(req.body.amount);
    if (!AMOUNTS.includes(value)) throw bad('INVALID_AMOUNT', 'Mệnh giá không hợp lệ');
    const carrier = carrierOf(phone);
    if (!carrier) throw bad('UNKNOWN_CARRIER', 'Không nhận diện được nhà mạng của số này');
    const price = Math.round(value * (1 - DISCOUNT));
    pin.consume(u, req.body.pinToken);

    const note = `Nap DT ${phone} menh gia ${money(value)}`;
    const result = await db.tx(async (c) => {
        if (req.body.cardId) {
            const r = await credit.charge(c, u.id, req.body.cardId, price, { merchant: carrier, note });
            const reward = await cashback.reward(c, u.id, { kinds: ['topup'], amount: price, sourceRef: r.tx.code });
            return { tx: null, cardTx: r.tx, card: r.card, balance: null, reward };
        }
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        if (acc.balance < price) {
            throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
        }
        await limits.check(c, u, acc.id, price);
        const tx = await ledger.post(c, acc, {
            code: txCode('TU'), direction: 'out', amount: price, type: 'topup', channel: 'system',
            counterpartyName: carrier, counterpartyAccount: phone, note, category: 'Nạp ĐT'
        });
        await notify.balanceChange(c, u.id, tx);
        const reward = await cashback.reward(c, u.id, { kinds: ['topup'], amount: price, sourceRef: tx.code, acc });
        return { tx, cardTx: null, card: null, balance: acc.balance, reward };
    });
    res.status(201).json({
        transaction: result.tx ? ledger.toJson(result.tx) : null, cardTransaction: cardPayJson(result), balance: result.balance,
        phone, carrier, faceValue: value, price, discount: value - price, reward: rewardJson(result.reward)
    });
}));

module.exports = { router, carrierOf, runAutopay, issueNewBills };
