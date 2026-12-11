/**
 * API /cards: thẻ của khách hàng. Mở thẻ ghi nợ, xem số thẻ, khoá / mở khoá, bật tắt từng quyền, báo mất, cấp lại,
 * đặt PIN thẻ, dư nợ và trả nợ thẻ tín dụng, nộp hồ sơ thẻ tín dụng.
 * Thẻ ghi nợ (napas, visa) mở được ngay. Thẻ tín dụng (platinum) phải nộp hồ sơ, nhân viên duyệt trên web nội bộ
 * (admin/credit.js + admin/approvals.js) rồi thẻ mới được phát hành bằng hàm issue() ở đây.
 * Mỗi người tối đa 1 thẻ đang dùng cho mỗi loại (CSDL có chỉ mục UNIQUE; trùng thì lỗi 23505).
 * Số thẻ là số giả do hệ thống tự sinh: đúng đầu số của từng loại và đúng số kiểm tra Luhn, nhưng không phải thẻ
 * thật.
 */
const express = require('express');
const crypto = require('crypto');
const bcrypt = require('bcryptjs');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const notify = require('../services/notify');
const credit = require('../services/credit');
const documents = require('./documents');
const { money } = require('../utils/format');
const { bad, forbidden, notFound, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** Sản phẩm thẻ: đầu số (BIN) và loại. */
const PRODUCTS = {
    napas: { name: 'Thẻ ghi nợ nội địa Napas', bin: '970499', credit: false },
    visa: { name: 'Thẻ ghi nợ quốc tế Visa', bin: '421966', credit: false },
    platinum: { name: 'Thẻ tín dụng Visa Platinum', bin: '453201', credit: true }
};
const MIN_CREDIT_INCOME = 5000000;

/**
 * Số kiểm tra Luhn = chữ số cuối cùng của số thẻ, tính từ 15 số đầu. Cách tính: đi từ phải sang trái, cứ cách 1 số
 * thì nhân đôi (ra trên 9 thì trừ 9), cộng tất cả lại; số kiểm tra là số cần thêm để tổng chia hết cho 10. Nhờ nó gõ
 * sai 1 chữ số là phát hiện được ngay.
 */
function luhnDigit(partial) {
    let sum = 0;
    for (let i = 0; i < partial.length; i++) {
        let d = Number(partial[partial.length - 1 - i]);
        if (i % 2 === 0) {
            d *= 2;
            if (d > 9) d -= 9;
        }
        sum += d;
    }
    return String((10 - (sum % 10)) % 10);
}

/** n chữ số ngẫu nhiên (dùng crypto, không dùng Math.random cho số thẻ / CVV). */
function randomDigits(n) {
    let s = '';
    while (s.length < n) s += crypto.randomInt(0, 10);
    return s;
}

/** Số thẻ 16 số: đầu số của loại thẻ + phần ngẫu nhiên + số kiểm tra Luhn. Trùng số đã có thì sinh lại. */
async function newNumber(client, bin) {
    for (;;) {
        const partial = bin + randomDigits(15 - bin.length);
        const number = partial + luhnDigit(partial);
        const r = await client.query('SELECT 1 FROM cards WHERE number = $1', [number]);
        if (!r.rows.length) return number;
    }
}

/** Hạn thẻ: 5 năm kể từ tháng phát hành (MM/YY). */
function expiry() {
    const d = new Date(Date.now() + 7 * 3600 * 1000);
    return String(d.getUTCMonth() + 1).padStart(2, '0') + '/' + String((d.getUTCFullYear() + 5) % 100).padStart(2, '0');
}

/** Phát hành thẻ mới cho người dùng (dùng chung cho mở thẻ, cấp lại, duyệt thẻ tín dụng). */
async function issue(client, userId, product, { physical = true, creditLimit = 0 } = {}) {
    const acc = (await client.query('SELECT id FROM accounts WHERE user_id = $1', [userId])).rows[0];
    const r = await client.query(
        `INSERT INTO cards (user_id, account_id, product, number, cvv, expiry, physical, credit_limit)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING *`,
        [userId, acc.id, product, await newNumber(client, PRODUCTS[product].bin), randomDigits(3), expiry(), physical, creditLimit]);
    return r.rows[0];
}

/** Mỗi tài khoản luôn có sẵn 1 thẻ ghi nợ nội địa (phát hành tự động lần đầu). */
async function ensureDefault(userId) {
    const r = await db.query(`SELECT 1 FROM cards WHERE user_id = $1 AND product = 'napas' LIMIT 1`, [userId]);
    if (r.rows.length) return;
    try {
        await db.tx((c) => issue(c, userId, 'napas', { physical: false }));
    } catch (e) {
        if (e.code !== '23505') throw e; // 2 request cùng lúc: request kia đã tạo rồi
    }
}

/** Che số thẻ, chỉ để lộ 4 số đầu và 4 số cuối. */
function masked(number) {
    return number.slice(0, 4) + ' •••• •••• ' + number.slice(12);
}

/** Thông tin thẻ trả cho app. Không bao giờ kèm số thẻ đầy đủ và CVV; muốn xem phải gọi /reveal kèm PIN. */
function cardJson(c) {
    return {
        id: c.id, product: c.product, name: PRODUCTS[c.product].name, credit: PRODUCTS[c.product].credit,
        numberMasked: masked(c.number), last4: c.number.slice(12), expiry: c.expiry, physical: c.physical,
        status: c.status, lockedBy: c.locked_by, online: c.online_pay, atm: c.atm, contactless: c.contactless,
        hasPin: !!c.pin_hash, creditLimit: c.credit_limit, creditUsed: c.credit_used,
        creditAvailable: Math.max(0, c.credit_limit - c.credit_used), createdAt: c.created_at
    };
}

/** Hồ sơ thẻ tín dụng trả cho app. */
function appJson(a) {
    if (!a) return null;
    return {
        code: a.code, status: a.status, income: a.income, requestedLimit: a.requested_limit,
        approvedLimit: a.approved_limit, reason: a.reason, createdAt: a.created_at, reviewedAt: a.reviewed_at
    };
}

/** Lấy thẻ theo id, chỉ khi là thẻ của người đang đăng nhập (thẻ người khác cũng báo không tìm thấy). */
async function myCard(userId, id, client = db) {
    const r = await client.query('SELECT * FROM cards WHERE id = $1 AND user_id = $2', [parseInt(id, 10) || 0, userId]);
    if (!r.rows.length) throw notFound('Không tìm thấy thẻ');
    return r.rows[0];
}

/** Thẻ đã báo mất hoặc đã đóng thì chặn mọi thao tác (trừ cấp lại). */
function mustBeUsable(card) {
    if (card.status === 'lost') throw forbidden('CARD_LOST', 'Thẻ đã báo mất, không thể thao tác');
    if (card.status === 'closed') throw forbidden('CARD_CLOSED', 'Thẻ đã đóng');
}

// GET /cards — thẻ đang có + hồ sơ thẻ tín dụng gần nhất
router.get('/', wrap(async (req, res) => {
    await ensureDefault(req.user.id);
    const cards = await db.query(`SELECT * FROM cards WHERE user_id = $1 AND status <> 'closed' ORDER BY id`, [req.user.id]);
    const app = await db.query('SELECT * FROM credit_applications WHERE user_id = $1 ORDER BY id DESC LIMIT 1', [req.user.id]);
    res.json({ cards: cards.rows.map(cardJson), creditApplication: appJson(app.rows[0]) });
}));

// POST /cards — mở thẻ ghi nợ (napas | visa). Thẻ tín dụng phải nộp hồ sơ để nhân viên duyệt.
router.post('/', wrap(async (req, res) => {
    const product = v.str(req.body.product);
    if (!PRODUCTS[product]) throw bad('INVALID_PRODUCT', 'Loại thẻ không hợp lệ');
    if (PRODUCTS[product].credit) throw bad('CREDIT_NEEDS_APPROVAL', 'Thẻ tín dụng cần nộp hồ sơ để ngân hàng xét duyệt');
    if (product === 'visa' && req.user.ekyc_status !== 'verified') {
        throw forbidden('EKYC_REQUIRED', 'Vui lòng xác thực CCCD trước khi mở thẻ quốc tế');
    }
    pin.consume(req.user, req.body.pinToken);
    let card;
    try {
        card = await db.tx(async (c) => {
            const k = await issue(c, req.user.id, product, { physical: req.body.physical !== false });
            await notify.add(c, req.user.id, {
                type: 'system', icon: 'shield', title: 'Mở thẻ thành công',
                body: `${PRODUCTS[product].name} ${masked(k.number)} đã sẵn sàng.`
                    + (k.physical ? ' Thẻ vật lý sẽ được giao trong 5–7 ngày làm việc.' : ' Thẻ phi vật lý dùng được ngay.')
            });
            return k;
        });
    } catch (e) {
        if (e.code === '23505') throw conflict('CARD_EXISTS', 'Bạn đã có thẻ này');
        throw e;
    }
    res.status(201).json({ card: cardJson(card) });
}));

// POST /cards/:id/reveal — xem đủ số thẻ + CVV (cần PIN giao dịch)
router.post('/:id/reveal', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    pin.consume(req.user, req.body.pinToken);
    const n = card.number;
    res.json({ number: `${n.slice(0, 4)} ${n.slice(4, 8)} ${n.slice(8, 12)} ${n.slice(12)}`, cvv: card.cvv, expiry: card.expiry });
}));

// PATCH /cards/:id — bật/tắt thanh toán online, rút ATM, không chạm
router.patch('/:id', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    const sets = [];
    const params = [card.id];
    for (const [key, col] of [['online', 'online_pay'], ['atm', 'atm'], ['contactless', 'contactless']]) {
        if (typeof req.body[key] === 'boolean') {
            params.push(req.body[key]);
            sets.push(`${col} = $${params.length}`);
        }
    }
    if (!sets.length) throw bad('NOTHING_TO_UPDATE', 'Không có thay đổi');
    const r = await db.query(`UPDATE cards SET ${sets.join(', ')}, updated_at = now() WHERE id = $1 RETURNING *`, params);
    res.json({ card: cardJson(r.rows[0]) });
}));

// POST /cards/:id/lock — khoá tạm (không cần PIN để khoá nhanh khi nghi bị lộ)
router.post('/:id/lock', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    const r = await db.query(
        `UPDATE cards SET status = 'locked', locked_by = COALESCE(locked_by, 'user'), updated_at = now() WHERE id = $1 RETURNING *`,
        [card.id]);
    res.json({ card: cardJson(r.rows[0]) });
}));

// POST /cards/:id/unlock — mở khoá (cần PIN). Thẻ do ngân hàng khoá thì phải liên hệ tổng đài.
router.post('/:id/unlock', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    if (card.locked_by === 'bank') {
        throw forbidden('CARD_LOCKED_BY_BANK', 'Thẻ đang bị ngân hàng tạm khoá. Vui lòng gọi 1900 1234 để được hỗ trợ.');
    }
    pin.consume(req.user, req.body.pinToken);
    const r = await db.query(`UPDATE cards SET status = 'active', locked_by = NULL, updated_at = now() WHERE id = $1 RETURNING *`, [card.id]);
    res.json({ card: cardJson(r.rows[0]) });
}));

// POST /cards/:id/report-lost — báo mất (khoá vĩnh viễn, có thể yêu cầu cấp lại)
router.post('/:id/report-lost', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    pin.consume(req.user, req.body.pinToken);
    const r = await db.tx(async (c) => {
        const u = await c.query(`UPDATE cards SET status = 'lost', updated_at = now() WHERE id = $1 RETURNING *`, [card.id]);
        await notify.add(c, req.user.id, {
            type: 'system', icon: 'shield', title: 'Đã báo mất thẻ',
            body: `Thẻ ${masked(card.number)} đã bị khoá vĩnh viễn. Bạn có thể yêu cầu cấp lại thẻ mới trong mục Thẻ.`
        });
        return u.rows[0];
    });
    res.json({ card: cardJson(r) });
}));

// POST /cards/:id/reissue — cấp lại thẻ mới (số thẻ mới) cho thẻ đã báo mất, cần PIN. Đóng thẻ cũ rồi phát hành thẻ
// mới cùng loại trong 1 transaction. Với thẻ tín dụng, hạn mức, dư nợ, giao dịch và sao kê được chuyển hết sang thẻ
// mới: mất thẻ không làm mất nợ
router.post('/:id/reissue', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    if (card.status !== 'lost') throw bad('CARD_NOT_LOST', 'Chỉ cấp lại thẻ đã báo mất');
    pin.consume(req.user, req.body.pinToken);
    const fresh = await db.tx(async (c) => {
        await c.query(`UPDATE cards SET status = 'closed', updated_at = now() WHERE id = $1`, [card.id]);
        const k = await issue(c, req.user.id, card.product, { physical: card.physical, creditLimit: card.credit_limit });
        if (card.credit_used > 0) await c.query('UPDATE cards SET credit_used = $1 WHERE id = $2', [card.credit_used, k.id]);
        // Dư nợ, giao dịch và sao kê đi theo thẻ mới
        await c.query('UPDATE card_transactions SET card_id = $2 WHERE card_id = $1', [card.id, k.id]);
        await c.query('UPDATE card_statements SET card_id = $2 WHERE card_id = $1', [card.id, k.id]);
        return k;
    });
    res.status(201).json({ card: cardJson(fresh) });
}));

// PUT /cards/:id/pin — đặt / đổi mã PIN thẻ (rút ATM, quẹt thẻ)
router.put('/:id/pin', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    mustBeUsable(card);
    const cardPin = v.digits(req.body.cardPin);
    if (!/^\d{4,6}$/.test(cardPin)) throw bad('INVALID_CARD_PIN', 'Mã PIN thẻ gồm 4 đến 6 chữ số');
    if (v.weakPin(cardPin)) throw bad('WEAK_PIN', 'Mã PIN quá dễ đoán (các số giống nhau hoặc liên tiếp)');
    pin.consume(req.user, req.body.pinToken);
    await db.query('UPDATE cards SET pin_hash = $1, updated_at = now() WHERE id = $2', [await bcrypt.hash(cardPin, 10), card.id]);
    res.json({ ok: true });
}));

// GET /cards/:id/credit — dư nợ, sao kê và giao dịch của thẻ tín dụng
router.get('/:id/credit', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    if (!PRODUCTS[card.product].credit) throw bad('NOT_CREDIT', 'Thẻ này không phải thẻ tín dụng');
    res.json(await credit.summary(card));
}));

// POST /cards/:id/repay — trả nợ thẻ tín dụng từ tài khoản thanh toán. body: amount, pinToken
router.post('/:id/repay', wrap(async (req, res) => {
    const card = await myCard(req.user.id, req.params.id);
    if (!PRODUCTS[card.product].credit) throw bad('NOT_CREDIT', 'Thẻ này không phải thẻ tín dụng');
    const amount = v.amount(req.body.amount);
    if (amount < 10000 && amount < card.credit_used) throw bad('AMOUNT_TOO_SMALL', 'Số tiền thanh toán tối thiểu 10.000 VND');
    pin.consume(req.user, req.body.pinToken);
    const r = await db.tx((c) => credit.repay(c, req.user, card.id, amount));
    res.status(201).json({ transaction: require('../services/ledger').toJson(r.tx), balance: r.balance, credit: await credit.summary(r.card) });
}));

// POST /cards/credit-applications — nộp hồ sơ thẻ tín dụng. Điều kiện: đã eKYC, thu nhập từ 5 triệu, hạn mức đề nghị
// 10–100 triệu tròn triệu, chưa có thẻ tín dụng và không có hồ sơ nào đang chờ. Giấy tờ đã tải lên trước
// (documentIds) được gắn vào hồ sơ trong cùng transaction, bắt buộc có sao kê lương
router.post('/credit-applications', wrap(async (req, res) => {
    const u = req.user;
    if (u.ekyc_status !== 'verified') throw forbidden('EKYC_REQUIRED', 'Vui lòng xác thực CCCD trước khi mở thẻ tín dụng');
    const income = v.amount(req.body.income);
    if (income < MIN_CREDIT_INCOME) throw bad('INCOME_TOO_LOW', `Thu nhập tối thiểu ${money(MIN_CREDIT_INCOME)} VND/tháng`);
    const limit = v.amount(req.body.requestedLimit);
    if (limit < 10000000 || limit > 100000000 || limit % 1000000 !== 0) {
        throw bad('INVALID_LIMIT', 'Hạn mức đề nghị từ 10 đến 100 triệu');
    }
    const open = await db.query(
        `SELECT 1 FROM credit_applications WHERE user_id = $1 AND status = 'pending'
         UNION ALL SELECT 1 FROM cards WHERE user_id = $1 AND product = 'platinum' AND status <> 'closed'`, [u.id]);
    if (open.rows.length) throw conflict('CREDIT_EXISTS', 'Bạn đã có thẻ tín dụng hoặc hồ sơ đang chờ duyệt');
    const code = 'TD' + Date.now().toString().slice(-8) + crypto.randomInt(10, 99);
    const r = await db.tx(async (c) => {
        const a = await c.query(
            `INSERT INTO credit_applications (code, user_id, income, income_source, job, requested_limit)
             VALUES ($1, $2, $3, $4, $5, $6) RETURNING *`,
            [code, u.id, income, v.str(req.body.incomeSource).slice(0, 60) || null, v.str(req.body.job).slice(0, 100) || null, limit]);
        await documents.attach(c, u.id, req.body.documentIds, { creditAppId: a.rows[0].id, required: ['salary'] });
        await notify.add(c, u.id, {
            type: 'system', icon: 'info', title: 'Đã nhận hồ sơ thẻ tín dụng',
            body: `Hồ sơ ${code} đang được xét duyệt, kết quả sẽ có trong 1–2 ngày làm việc.`
        });
        return a.rows[0];
    });
    res.status(201).json({ application: appJson(r) });
}));

module.exports = { router, issue, cardJson, appJson, masked, PRODUCTS, ensureDefault };
