/**
 * API /auth: OTP khi chưa đăng nhập, mở tài khoản, đăng nhập, đổi token, đăng xuất, đặt lại mật khẩu. Đăng nhập bằng
 * khuôn mặt nằm riêng ở routes/face.js.
 * Mỗi lần đăng nhập tạo 1 dòng trong bảng sessions (1 thiết bị = 1 phiên). Access token ghi mã phiên bên trong, nên
 * thu hồi phiên (đăng xuất, đổi mật khẩu, đăng xuất từ xa) là token của máy đó hết dùng được ngay.
 * Mật khẩu và PIN lưu dạng băm bcrypt; refresh token lưu dạng băm SHA-256. Trong CSDL không có bản gốc của cả ba.
 */
const express = require('express');
const bcrypt = require('bcryptjs');
const rateLimit = require('express-rate-limit');
const db = require('../db');
const config = require('../config');
const v = require('../utils/validate');
const otp = require('../services/otp');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const cards = require('./cards');
const { signAccess, verify, randomToken, sha256 } = require('../utils/tokens');
const { upperVi } = require('../utils/format');
const { bad, unauthorized, conflict, forbidden, locked } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();

// Chặn dò mật khẩu / spam OTP theo IP: mỗi IP tối đa 100 lần gọi các API nhạy cảm trong 15 phút. Đây là lớp chặn thô;
// chặn chính xác theo từng tài khoản (sai 5 lần khoá 15 phút) nằm trong /login
const strict = rateLimit({ windowMs: 15 * 60 * 1000, limit: 100, standardHeaders: true, legacyHeaders: false,
    message: { error: { code: 'TOO_MANY_REQUESTS', message: 'Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút' } } });

const MAX_LOGIN_FAILS = 5;

/** Tên máy do app gửi lên ("Samsung SM-A546E"...), để hiện trong danh sách Thiết bị đã đăng nhập. */
function deviceName(req) {
    return v.str(req.body.deviceName).slice(0, 100) || 'Không rõ';
}

/**
 * Tạo phiên đăng nhập mới, trả về access + refresh token. Refresh token gốc chỉ xuất hiện đúng 1 lần trong câu trả
 * lời này, CSDL chỉ giữ bản băm.
 */
async function createSession(client, user, req) {
    const refresh = randomToken();
    const s = await client.query(
        `INSERT INTO sessions (user_id, refresh_hash, device_name, ip, expires_at)
         VALUES ($1, $2, $3, $4, now() + make_interval(days => $5)) RETURNING id`,
        [user.id, sha256(refresh), deviceName(req), req.ip, config.refreshDays]);
    return { accessToken: signAccess(user, s.rows[0].id), refreshToken: refresh, sessionId: s.rows[0].id };
}

/**
 * Sinh số tài khoản 10 số bắt đầu bằng 10. Sinh ngẫu nhiên rồi kiểm tra trùng, trùng thì sinh lại (cột account_no còn
 * có ràng buộc UNIQUE chặn lớp cuối).
 */
async function newAccountNo(client) {
    for (;;) {
        const no = '10' + String(Math.floor(Math.random() * 1e8)).padStart(8, '0');
        const r = await client.query('SELECT 1 FROM accounts WHERE account_no = $1', [no]);
        if (!r.rows.length) return no;
    }
}

/** Phần thông tin người dùng trả cho app (không bao giờ kèm các cột băm mật khẩu / PIN). */
function userJson(u) {
    return { id: u.id, fullName: u.full_name, phone: u.phone, email: u.email, ekycStatus: u.ekyc_status };
}

// ---------- OTP (chưa đăng nhập: mở tài khoản, quên mật khẩu) ----------

// POST /auth/otp — xin mã OTP khi CHƯA đăng nhập (mở tài khoản, quên mật khẩu). Kiểm tra trước khi gửi mã: đăng ký
// thì SĐT / email chưa ai dùng; quên mật khẩu thì SĐT và email phải cùng thuộc 1 tài khoản (chỉ biết SĐT của người
// khác thì không xin được mã). SĐT được cất vào payload của mã để bước sau đối chiếu
router.post('/otp', strict, wrap(async (req, res) => {
    const purpose = req.body.purpose;
    const email = v.email(req.body.email);
    const phone = v.phone(req.body.phone);

    if (purpose === 'register') {
        const r = await db.query('SELECT phone, email FROM users WHERE phone = $1 OR email = $2', [phone, email]);
        if (r.rows.some((u) => u.phone === phone)) throw conflict('PHONE_EXISTS', 'Số điện thoại đã được đăng ký');
        if (r.rows.length) throw conflict('EMAIL_EXISTS', 'Email đã được sử dụng cho tài khoản khác');
        return res.json(await otp.send({ purpose, email, payload: { phone } }));
    }
    if (purpose === 'reset_password') {
        const r = await db.query('SELECT id FROM users WHERE phone = $1 AND email = $2', [phone, email]);
        if (!r.rows.length) throw bad('ACCOUNT_NOT_MATCH', 'Số điện thoại và email không khớp với tài khoản nào');
        return res.json(await otp.send({ purpose, email, userId: r.rows[0].id, payload: { phone } }));
    }
    throw bad('INVALID_PURPOSE', 'Loại OTP không hợp lệ');
}));

/** Dùng chung cho mọi loại OTP (cả khi đã đăng nhập). */
router.post('/otp/verify', strict, wrap(async (req, res) => {
    res.json(await otp.verify(req.body.otpId, v.str(req.body.code)));
}));

// ---------- Mở tài khoản ----------

// POST /auth/register — mở tài khoản. Cần verifyToken của OTP đăng ký, và email + SĐT phải đúng là cặp đã dùng lúc
// xin mã (OTP_MISMATCH), không thì xác thực email A rồi đăng ký bằng email B.
// Mọi thứ tạo trong 1 transaction: người dùng, tài khoản thanh toán, thẻ Napas phi vật lý, tiền thưởng chào mừng (ghi
// qua sổ cái như 1 giao dịch bình thường), thông báo, phiên đăng nhập. Lỗi ở bước nào cũng không để lại tài khoản dở
// dang.
// Kiểm tra trùng lần nữa bên trong transaction vì từ lúc xin OTP tới giờ có thể đã có người khác đăng ký số đó
router.post('/register', strict, wrap(async (req, res) => {
    const t = verify(req.body.verifyToken, 'otp');
    if (!t || t.purpose !== 'register') throw forbidden('OTP_REQUIRED', 'Vui lòng xác thực OTP trước khi mở tài khoản');

    const fullName = upperVi(v.fullName(req.body.fullName));
    const phone = v.phone(req.body.phone);
    const email = v.email(req.body.email);
    const password = v.password(req.body.password);
    const pin = v.pin(req.body.pin);
    if (email !== t.target || phone !== t.payload.phone) {
        throw forbidden('OTP_MISMATCH', 'Thông tin không khớp với lúc nhận mã OTP');
    }
    const weak = v.weakPin(pin);
    if (weak) throw bad('WEAK_PIN', weak);

    const passwordHash = await bcrypt.hash(password, 10);
    const pinHash = await bcrypt.hash(pin, 10);

    const result = await db.tx(async (c) => {
        const dup = await c.query('SELECT phone FROM users WHERE phone = $1 OR email = $2', [phone, email]);
        if (dup.rows.length) throw conflict('ACCOUNT_EXISTS', 'Số điện thoại hoặc email đã được đăng ký');

        const u = (await c.query(
            `INSERT INTO users (full_name, phone, email, password_hash, pin_hash)
             VALUES ($1, $2, $3, $4, $5) RETURNING *`, [fullName, phone, email, passwordHash, pinHash])).rows[0];
        const acc = (await c.query('INSERT INTO accounts (user_id, account_no) VALUES ($1, $2) RETURNING *',
            [u.id, await newAccountNo(c)])).rows[0];

        // Mở tài khoản xong cấp luôn thẻ ghi nợ nội địa phi vật lý
        await cards.issue(c, u.id, 'napas', { physical: false });

        if (config.welcomeBonus > 0) {
            const bonus = await ledger.post(c, acc, {
                direction: 'in', amount: config.welcomeBonus, type: 'bonus', channel: 'system',
                counterpartyName: 'BANKING APP', note: 'Qua tang mo tai khoan moi', category: 'Thu nhập'
            });
            await notify.balanceChange(c, u.id, bonus);
        }
        await notify.add(c, u.id, {
            type: 'system', icon: 'shield', title: 'Chào mừng bạn đến với Banking App',
            body: `Tài khoản ${acc.account_no} đã sẵn sàng. Xác thực CCCD để chuyển tiền tới 200 triệu/ngày.`
        });
        const tokens = await createSession(c, u, req);
        return { user: u, account: acc, tokens };
    });

    res.status(201).json({
        ...result.tokens,
        user: userJson(result.user),
        account: { accountNo: result.account.account_no, balance: result.account.balance }
    });
}));

// ---------- Đăng nhập ----------

// POST /auth/login — đăng nhập bằng SĐT + mật khẩu. Sai 5 lần thì khoá đăng nhập 15 phút rồi đưa bộ đếm về 0. Tăng bộ
// đếm và đặt giờ khoá trong cùng 1 câu UPDATE để gửi dồn nhiều request cũng không vượt được 5 lần. Đăng nhập đúng thì
// xoá bộ đếm
router.post('/login', strict, wrap(async (req, res) => {
    const phone = v.digits(req.body.phone);
    const password = typeof req.body.password === 'string' ? req.body.password : '';
    if (!phone || !password) throw bad('MISSING_FIELDS', 'Nhập số điện thoại và mật khẩu');

    const r = await db.query('SELECT * FROM users WHERE phone = $1', [phone]);
    const u = r.rows[0];
    // Không nói rõ sai sđt hay sai mật khẩu để tránh dò tài khoản
    if (!u) throw unauthorized('Số điện thoại hoặc mật khẩu không đúng', 'WRONG_CREDENTIALS');
    if (u.status !== 'active') throw forbidden('ACCOUNT_LOCKED', 'Tài khoản đang bị khoá, vui lòng gọi 1900 1234');
    if (u.login_locked_until && u.login_locked_until > new Date()) {
        const mins = Math.ceil((u.login_locked_until - Date.now()) / 60000);
        throw locked('LOGIN_LOCKED', `Bạn nhập sai mật khẩu ${MAX_LOGIN_FAILS} lần. Thử lại sau ${mins} phút hoặc dùng Quên mật khẩu.`);
    }

    if (!(await bcrypt.compare(password, u.password_hash))) {
        const f = await db.query(
            `UPDATE users SET login_failed = login_failed + 1,
                login_locked_until = CASE WHEN login_failed + 1 >= $2 THEN now() + interval '15 minutes' END
             WHERE id = $1 RETURNING login_failed`, [u.id, MAX_LOGIN_FAILS]);
        const fails = f.rows[0].login_failed;
        if (fails >= MAX_LOGIN_FAILS) {
            await db.query('UPDATE users SET login_failed = 0 WHERE id = $1', [u.id]);
            throw locked('LOGIN_LOCKED', `Bạn nhập sai mật khẩu ${MAX_LOGIN_FAILS} lần. Tài khoản tạm khoá đăng nhập 15 phút.`);
        }
        throw unauthorized(`Số điện thoại hoặc mật khẩu không đúng (còn ${MAX_LOGIN_FAILS - fails} lần thử)`, 'WRONG_CREDENTIALS');
    }

    await db.query('UPDATE users SET login_failed = 0, login_locked_until = NULL WHERE id = $1', [u.id]);
    const tokens = await createSession(db, u, req);
    const acc = (await db.query('SELECT account_no, balance FROM accounts WHERE user_id = $1', [u.id])).rows[0];
    res.json({ ...tokens, user: userJson(u), account: { accountNo: acc.account_no, balance: acc.balance } });
}));

// POST /auth/refresh — đổi refresh token lấy access token mới. Mỗi lần đổi, refresh token cũng được thay luôn (xoay
// vòng): token cũ hết hiệu lực ngay, nên token bị lộ chỉ dùng được tới lần đổi kế tiếp của chủ máy. Vì vậy app phải
// xếp hàng khi nhiều request cùng dính 401, chỉ 1 request đi đổi (xem ApiClient.authenticate bên app)
router.post('/refresh', wrap(async (req, res) => {
    const token = v.str(req.body.refreshToken);
    if (!token) throw unauthorized();
    const r = await db.query(
        `SELECT s.id AS session_id, u.* FROM sessions s JOIN users u ON u.id = s.user_id
         WHERE s.refresh_hash = $1 AND s.revoked_at IS NULL AND s.expires_at > now()`, [sha256(token)]);
    if (!r.rows.length) throw unauthorized('Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại', 'SESSION_EXPIRED');
    const row = r.rows[0];
    if (row.status !== 'active') throw forbidden('ACCOUNT_LOCKED', 'Tài khoản đang bị khoá, vui lòng gọi 1900 1234');

    const sessionId = row.session_id;
    const fresh = randomToken();
    await db.query('UPDATE sessions SET refresh_hash = $1, last_used_at = now(), ip = $2 WHERE id = $3',
        [sha256(fresh), req.ip, sessionId]);
    res.json({ accessToken: signAccess(row, sessionId), refreshToken: fresh, sessionId });
}));

// POST /auth/logout — thu hồi phiên của máy đang gọi (các máy khác vẫn đăng nhập)
router.post('/logout', requireAuth, wrap(async (req, res) => {
    await db.query('UPDATE sessions SET revoked_at = now() WHERE id = $1', [req.sessionId]);
    // Thiết bị đăng xuất thì thôi nhận thông báo đẩy
    await db.query('DELETE FROM device_tokens WHERE session_id = $1', [req.sessionId]);
    res.json({ ok: true });
}));

// ---------- Quên mật khẩu ----------

// POST /auth/password/reset — đặt mật khẩu mới sau OTP quên mật khẩu. Người dùng lấy theo uid nằm trong verifyToken
// chứ không theo dữ liệu app gửi. Mật khẩu mới không được trùng mật khẩu hiện tại và 2 mật khẩu trước đó
// (password_history giữ 2 bản băm cũ). Xong thì thu hồi MỌI phiên: ai đang đăng nhập bằng mật khẩu cũ đều bị đẩy ra
router.post('/password/reset', strict, wrap(async (req, res) => {
    const t = verify(req.body.verifyToken, 'otp');
    if (!t || t.purpose !== 'reset_password' || !t.uid) throw forbidden('OTP_REQUIRED', 'Vui lòng xác thực OTP lại');
    const password = v.password(req.body.newPassword);

    const u = (await db.query('SELECT * FROM users WHERE id = $1', [t.uid])).rows[0];
    if (!u) throw bad('ACCOUNT_NOT_FOUND', 'Không tìm thấy tài khoản');
    for (const old of [u.password_hash, ...u.password_history]) {
        if (await bcrypt.compare(password, old)) throw bad('PASSWORD_REUSED', 'Mật khẩu mới phải khác 3 mật khẩu gần nhất');
    }

    const hash = await bcrypt.hash(password, 10);
    await db.tx(async (c) => {
        await c.query(
            `UPDATE users SET password_hash = $1, password_history = $2, login_failed = 0,
                login_locked_until = NULL, updated_at = now() WHERE id = $3`,
            [hash, [u.password_hash, ...u.password_history].slice(0, 2), u.id]);
        await c.query('UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL', [u.id]);
        await notify.add(c, u.id, {
            type: 'system', icon: 'shield', title: 'Mật khẩu đã được đặt lại',
            body: 'Bạn vừa đặt lại mật khẩu. Nếu không phải bạn, hãy gọi ngay 1900 1234.'
        });
    });
    res.json({ ok: true });
}));

module.exports = { router, userJson };
