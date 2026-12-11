/**
 * API /wallets: liên kết ví điện tử với tài khoản, đổi hạn mức, tạm khoá, huỷ liên kết, nạp tiền vào ví và rút về.
 * Phần ví là mô phỏng phía ngân hàng: không gọi sang hệ thống của MoMo, ZaloPay... "Nạp vào ví" là trừ tài khoản và
 * ghi 1 giao dịch loại wallet (mã ví nằm ở cột counterparty_bank), "rút về" là cộng lại.
 * Mỗi liên kết có hạn mức ngày RIÊNG của ví (2 / 5 / 10 / 20 triệu). Nạp vào ví phải qua cả 2 lớp: hạn mức của ví và
 * hạn mức ngày chung của tài khoản.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const notify = require('../services/notify');
const limits = require('../services/limits');
const ledger = require('../services/ledger');
const { verify } = require('../utils/tokens');
const { money, txCode, startOfTodayVN } = require('../utils/format');
const { bad, forbidden, notFound, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** Ví đối tác hỗ trợ liên kết (chỉ hiện chữ cái, không dùng logo thật). */
const WALLETS = {
    momo: 'Ví MoMo', zalopay: 'ZaloPay', vnpay: 'Ví VNPAY', shopeepay: 'ShopeePay', cake: 'Cake', viettel: 'Viettel Money'
};
const LIMITS = [2000000, 5000000, 10000000, 20000000];
const MIN_AMOUNT = 10000;

/** Kiểm tra mã ví có nằm trong danh sách hỗ trợ không. */
function walletKey(k) {
    const key = v.str(k).toLowerCase();
    if (!WALLETS[key]) throw bad('INVALID_WALLET', 'Ví không được hỗ trợ');
    return key;
}

/** Tổng tiền đã nạp vào 1 ví trong hôm nay (giờ Việt Nam), cộng từ sổ giao dịch. */
async function usedToday(client, userId, wallet) {
    const acc = (await client.query('SELECT id FROM accounts WHERE user_id = $1', [userId])).rows[0];
    const r = await client.query(
        `SELECT COALESCE(SUM(amount), 0) AS used FROM transactions
         WHERE account_id = $1 AND type = 'wallet' AND direction = 'out' AND counterparty_bank = $2 AND created_at >= $3`,
        [acc.id, wallet, startOfTodayVN()]);
    return r.rows[0].used;
}

/** Thông tin liên kết trả cho app, kèm số đã dùng hôm nay. */
async function linkJson(client, l) {
    return {
        wallet: l.wallet, name: WALLETS[l.wallet], walletPhone: l.wallet_phone, dailyLimit: l.daily_limit, enabled: l.enabled,
        linkedAt: l.linked_at, usedToday: await usedToday(client, l.user_id, l.wallet)
    };
}

/** Liên kết đang còn hiệu lực của mình với 1 ví, chưa liên kết thì báo 404. */
async function myLink(userId, wallet, client = db) {
    const r = await client.query(`SELECT * FROM wallet_links WHERE user_id = $1 AND wallet = $2 AND status = 'linked'`, [userId, wallet]);
    if (!r.rows.length) throw notFound('Ví chưa được liên kết');
    return r.rows[0];
}

// GET /wallets — ví đang liên kết + giao dịch qua ví gần đây
router.get('/', wrap(async (req, res) => {
    const links = await db.query(`SELECT * FROM wallet_links WHERE user_id = $1 AND status = 'linked' ORDER BY linked_at`, [req.user.id]);
    const acc = (await db.query('SELECT id FROM accounts WHERE user_id = $1', [req.user.id])).rows[0];
    const tx = await db.query(`SELECT * FROM transactions WHERE account_id = $1 AND type = 'wallet' ORDER BY id DESC LIMIT 50`, [acc.id]);
    const items = [];
    for (const l of links.rows) items.push(await linkJson(db, l));
    res.json({
        supported: Object.entries(WALLETS).map(([key, name]) => ({ key, name })), limits: LIMITS,
        links: items, transactions: tx.rows.map(ledger.toJson)
    });
}));

// POST /wallets — liên kết ví: wallet, walletPhone (mặc định SĐT tài khoản), dailyLimit,
// xác thực bằng verifyToken (OTP email, purpose "confirm") hoặc pinToken
router.post('/', wrap(async (req, res) => {
    const u = req.user;
    const wallet = walletKey(req.body.wallet);
    const limit = Number(req.body.dailyLimit) || 5000000;
    if (!LIMITS.includes(limit)) throw bad('INVALID_LIMIT', 'Hạn mức không hợp lệ');
    const phone = req.body.walletPhone ? v.phone(req.body.walletPhone) : u.phone;
    if (phone !== u.phone) throw forbidden('PHONE_MISMATCH', 'Ví phải đăng ký bằng chính số điện thoại của tài khoản ngân hàng');
    if (req.body.verifyToken) {
        const t = verify(req.body.verifyToken, 'otp');
        if (!t || t.purpose !== 'confirm' || t.uid !== String(u.id)) {
            throw forbidden('OTP_REQUIRED', 'Mã xác thực đã hết hạn, vui lòng thử lại');
        }
    } else {
        pin.consume(u, req.body.pinToken);
    }
    let link;
    try {
        link = await db.tx(async (c) => {
            const r = await c.query(`INSERT INTO wallet_links (user_id, wallet, wallet_phone, daily_limit) VALUES ($1,$2,$3,$4) RETURNING *`,
                [u.id, wallet, phone, limit]);
            await notify.add(c, u.id, { type: 'system', icon: 'shield', title: `Liên kết ${WALLETS[wallet]} thành công`,
                body: `Ví được trừ tiền tối đa ${money(limit)} VND/ngày từ tài khoản của bạn. Có thể huỷ liên kết bất cứ lúc nào.` });
            return r.rows[0];
        });
    } catch (e) {
        if (e.code === '23505') throw conflict('ALREADY_LINKED', 'Ví này đã được liên kết');
        throw e;
    }
    res.status(201).json({ link: await linkJson(db, link) });
}));

// PATCH /wallets/:wallet — đổi hạn mức / tạm khoá ví. Đổi hạn mức (dailyLimit) phải kèm pinToken, vì nâng hạn mức là
// mở đường cho tiền ra khỏi tài khoản nhiều hơn; app hỏi PIN thôi thì chưa đủ, gọi thẳng API vẫn đổi được. Tạm khoá /
// mở lại (enabled) không cần PIN: khoá là thao tác tự bảo vệ, còn mở lại thì lúc nạp tiền vẫn bị hỏi PIN
router.patch('/:wallet', wrap(async (req, res) => {
    const l = await myLink(req.user.id, walletKey(req.params.wallet));
    const sets = [];
    const params = [l.id];
    if (req.body.dailyLimit !== undefined) {
        const limit = Number(req.body.dailyLimit);
        if (!LIMITS.includes(limit)) throw bad('INVALID_LIMIT', 'Hạn mức không hợp lệ');
        // Kiểm tra giá trị xong mới tiêu pinToken, để gửi sai hạn mức không làm mất lượt nhập PIN
        pin.consume(req.user, req.body.pinToken);
        params.push(limit);
        sets.push(`daily_limit = $${params.length}`);
    }
    if (typeof req.body.enabled === 'boolean') {
        params.push(req.body.enabled);
        sets.push(`enabled = $${params.length}`);
    }
    if (!sets.length) throw bad('NOTHING_TO_UPDATE', 'Không có thay đổi');
    const r = await db.query(`UPDATE wallet_links SET ${sets.join(', ')} WHERE id = $1 RETURNING *`, params);
    res.json({ link: await linkJson(db, r.rows[0]) });
}));

// DELETE /wallets/:wallet — huỷ liên kết
router.delete('/:wallet', wrap(async (req, res) => {
    const wallet = walletKey(req.params.wallet);
    const l = await myLink(req.user.id, wallet);
    await db.tx(async (c) => {
        await c.query(`UPDATE wallet_links SET status = 'unlinked', unlinked_at = now() WHERE id = $1`, [l.id]);
        await notify.add(c, req.user.id, { type: 'system', icon: 'shield', title: `Đã huỷ liên kết ${WALLETS[wallet]}`,
            body: 'Ví không còn được trừ tiền từ tài khoản của bạn.' });
    });
    res.json({ ok: true });
}));

/**
 * Nạp tiền vào ví (direction 'out': trừ tài khoản) hoặc rút tiền từ ví về (direction 'in': cộng tài khoản). Cần
 * pinToken.
 * Chỉ chiều nạp mới bị kiểm tra hạn mức ví, số dư và hạn mức ngày của tài khoản. Chiều rút về là tiền vào nên không
 * giới hạn (và vì là mô phỏng nên không kiểm tra số dư bên ví).
 */
async function move(req, res, direction) {
    const u = req.user;
    const wallet = walletKey(req.params.wallet);
    const amount = v.amount(req.body.amount);
    if (amount < MIN_AMOUNT) throw bad('AMOUNT_TOO_SMALL', `Số tiền tối thiểu ${money(MIN_AMOUNT)} VND`);
    pin.consume(u, req.body.pinToken);
    const result = await db.tx(async (c) => {
        const l = await myLink(u.id, wallet, c);
        if (!l.enabled) throw forbidden('WALLET_DISABLED', 'Ví đang tạm khoá, hãy bật lại trong mục Ví liên kết');
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0].id);
        if (direction === 'out') {
            const used = await usedToday(c, u.id, wallet);
            if (used + amount > l.daily_limit) {
                throw bad('WALLET_LIMIT', `Vượt hạn mức ví hôm nay (đã dùng ${money(used)} / ${money(l.daily_limit)} VND)`, { usedToday: used });
            }
            if (acc.balance < amount) throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
            await limits.check(c, u, acc.id, amount);
        }
        const tx = await ledger.post(c, acc, {
            code: txCode('WL'), direction, amount, type: 'wallet', channel: 'wallet',
            counterpartyName: WALLETS[wallet].toUpperCase(), counterpartyAccount: l.wallet_phone, counterpartyBank: wallet,
            note: direction === 'out' ? `Nap tien vao ${WALLETS[wallet]}` : `Rut tien tu ${WALLETS[wallet]}`,
            category: direction === 'out' ? 'Ví điện tử' : 'Thu nhập'
        });
        await notify.balanceChange(c, u.id, tx);
        return { tx, balance: acc.balance };
    });
    res.status(201).json({ transaction: ledger.toJson(result.tx), balance: result.balance });
}

// POST /wallets/:wallet/topup và /withdraw — body: amount, pinToken
router.post('/:wallet/topup', wrap((req, res) => move(req, res, 'out')));
router.post('/:wallet/withdraw', wrap((req, res) => move(req, res, 'in')));

module.exports = { router, WALLETS };
