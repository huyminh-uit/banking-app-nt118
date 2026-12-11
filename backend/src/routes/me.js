/**
 * API /me: hồ sơ của người đang đăng nhập và các thao tác tự phục vụ — OTP khi đã đăng nhập, đổi email / SĐT, đổi mật
 * khẩu, mã PIN, hạn mức ngày, danh sách thiết bị đang đăng nhập.
 * Các hằng hạn mức ở đầu file được file khác dùng lại (routes/transfers.js), sửa ở đây là đổi cho cả hệ thống.
 */
const express = require('express');
const bcrypt = require('bcryptjs');
const db = require('../db');
const v = require('../utils/validate');
const otp = require('../services/otp');
const pin = require('../services/pin');
const face = require('./face');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const { effectiveDaily, UNVERIFIED_DAILY } = require('../services/limits');
const { verify } = require('../utils/tokens');
const { upperVi, startOfTodayVN } = require('../utils/format');
const { bad, forbidden, conflict, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const PER_TRANSACTION = 100000000;   // 100 triệu / giao dịch
const MIN_DAILY = 10000000;
const MAX_DAILY = 500000000;
const FACE_THRESHOLD = 10000000;     // trên 10 triệu phải xác thực khuôn mặt (QĐ 2345/QĐ-NHNN)

/** '2004-04-15' -> '15/04/2004' */
function dateOnly(d) {
    if (!d) return null;
    const [y, m, day] = String(d).split('-');
    return `${day}/${m}/${y}`;
}

/** "079204001234" -> "0792••••••34" */
function maskId(id) {
    if (!id || id.length < 6) return id;
    return id.slice(0, 4) + '•'.repeat(id.length - 6) + id.slice(-2);
}


/** Hồ sơ trả cho app. Số CCCD luôn được che bớt, app không bao giờ nhận số đầy đủ. */
async function profileJson(u) {
    const acc = (await db.query('SELECT account_no, balance FROM accounts WHERE user_id = $1', [u.id])).rows[0];
    return {
        id: u.id,
        fullName: u.full_name,
        phone: u.phone,
        email: u.email,
        dob: dateOnly(u.dob),
        gender: u.gender,
        idNumberMasked: maskId(u.id_number),
        idIssued: dateOnly(u.id_issued),
        address: u.address,
        ekycStatus: u.ekyc_status,
        hasPin: !!u.pin_hash,
        createdAt: u.created_at,
        account: { accountNo: acc.account_no, balance: acc.balance }
    };
}

// GET /me — hồ sơ đầy đủ (màn Thông tin cá nhân)
router.get('/', wrap(async (req, res) => {
    res.json(await profileJson(req.user));
}));

// ---------- OTP khi đã đăng nhập ----------

// POST /me/otp — xin mã OTP khi ĐÃ đăng nhập. Email nhận mã do server quyết định theo mục đích: đổi email thì gửi tới
// email MỚI, còn lại gửi tới email hiện tại của tài khoản. Giá trị mới (email / SĐT) được cất vào payload của mã ngay
// lúc này
router.post('/otp', wrap(async (req, res) => {
    const u = req.user;
    const purpose = req.body.purpose;
    if (purpose === 'change_email') {
        const newEmail = v.email(req.body.newEmail);
        if (newEmail === u.email) throw bad('SAME_EMAIL', 'Email này đang được sử dụng');
        const dup = await db.query('SELECT 1 FROM users WHERE email = $1', [newEmail]);
        if (dup.rows.length) throw conflict('EMAIL_EXISTS', 'Email đã được sử dụng cho tài khoản khác');
        // Gửi mã tới email MỚI để chắc chắn người dùng sở hữu email đó
        return res.json(await otp.send({ purpose, email: newEmail, userId: u.id, payload: { newEmail } }));
    }
    if (purpose === 'change_phone') {
        const newPhone = v.phone(req.body.newPhone);
        if (newPhone === u.phone) throw bad('SAME_PHONE', 'Số điện thoại này đang được sử dụng');
        const dup = await db.query('SELECT 1 FROM users WHERE phone = $1', [newPhone]);
        if (dup.rows.length) throw conflict('PHONE_EXISTS', 'Số điện thoại đã được đăng ký');
        return res.json(await otp.send({ purpose, email: u.email, userId: u.id, payload: { newPhone } }));
    }
    if (purpose === 'change_password' || purpose === 'confirm') {
        return res.json(await otp.send({ purpose, email: u.email, userId: u.id }));
    }
    throw bad('INVALID_PURPOSE', 'Loại OTP không hợp lệ');
}));

/**
 * Kiểm tra verifyToken gửi kèm: phải đúng mục đích và đúng là của người đang đăng nhập. Trả nội dung token (có
 * payload đã cất lúc xin mã).
 */
function takeOtp(req, purpose) {
    const t = verify(req.body.verifyToken, 'otp');
    if (!t || t.purpose !== purpose || t.uid !== String(req.user.id)) {
        throw forbidden('OTP_REQUIRED', 'Vui lòng xác thực OTP lại');
    }
    return t;
}

// PUT /me/email — đổi email. Email mới lấy từ payload trong verifyToken, KHÔNG lấy từ body, nên không thể xác thực
// email A rồi đổi thành email B. Vẫn bắt lỗi trùng (23505) vì trong lúc chờ OTP có thể người khác vừa đăng ký email
// đó
router.put('/email', wrap(async (req, res) => {
    const t = takeOtp(req, 'change_email');
    try {
        await db.query('UPDATE users SET email = $1, updated_at = now() WHERE id = $2', [t.payload.newEmail, req.user.id]);
    } catch (e) {
        if (e.code === '23505') throw conflict('EMAIL_EXISTS', 'Email đã được sử dụng cho tài khoản khác');
        throw e;
    }
    await notify.add(db, req.user.id, { type: 'system', icon: 'shield', title: 'Đã cập nhật email',
        body: `Email nhận thông báo và mã OTP đã đổi thành ${t.payload.newEmail}.` });
    res.json(await profileJson({ ...req.user, email: t.payload.newEmail }));
}));

// PUT /me/phone — đổi SĐT đăng nhập, cách làm giống đổi email
router.put('/phone', wrap(async (req, res) => {
    const t = takeOtp(req, 'change_phone');
    try {
        await db.query('UPDATE users SET phone = $1, updated_at = now() WHERE id = $2', [t.payload.newPhone, req.user.id]);
    } catch (e) {
        if (e.code === '23505') throw conflict('PHONE_EXISTS', 'Số điện thoại đã được đăng ký');
        throw e;
    }
    await notify.add(db, req.user.id, { type: 'system', icon: 'shield', title: 'Đã cập nhật số điện thoại',
        body: `Số điện thoại đăng nhập đã đổi thành ${t.payload.newPhone}.` });
    res.json(await profileJson({ ...req.user, phone: t.payload.newPhone }));
}));

// ---------- Mật khẩu ----------

/** Kiểm tra mật khẩu hiện tại trước khi gửi OTP (màn 54). */
router.post('/password/check', wrap(async (req, res) => {
    const ok = await bcrypt.compare(String(req.body.password || ''), req.user.password_hash);
    if (!ok) throw bad('WRONG_PASSWORD', 'Mật khẩu hiện tại không đúng');
    res.json({ ok: true });
}));

// PUT /me/password — đổi mật khẩu. Cần: verifyToken của OTP đổi mật khẩu, mật khẩu hiện tại đúng, mật khẩu mới không
// trùng 3 mật khẩu gần nhất, và faceToken (POST /face/verify cấp sau khi so khớp khuôn mặt).
// faceToken chỉ bắt buộc với tài khoản có khuôn mặt để so: đã xác thực CCCD hoặc đã có mẫu khuôn mặt. Tài khoản chưa
// eKYC thì server không có gì để so (/face/verify trả EKYC_REQUIRED) nên chỉ cần OTP + mật khẩu cũ.
// faceToken được tiêu SAU CÙNG, khi các điều kiện khác đã đạt, để gõ sai mật khẩu không phải quét mặt lại.
// Xong thì đăng xuất mọi thiết bị kể cả máy đang dùng, trả về số thiết bị KHÁC bị đăng xuất để app hiện thông báo
router.put('/password', wrap(async (req, res) => {
    takeOtp(req, 'change_password');
    const u = req.user;
    if (!(await bcrypt.compare(String(req.body.currentPassword || ''), u.password_hash))) {
        throw bad('WRONG_PASSWORD', 'Mật khẩu hiện tại không đúng');
    }
    const password = v.password(req.body.newPassword);
    for (const old of [u.password_hash, ...u.password_history]) {
        if (await bcrypt.compare(password, old)) throw bad('PASSWORD_REUSED', 'Mật khẩu mới phải khác 3 mật khẩu gần nhất');
    }
    if (u.face_descriptor || u.ekyc_status === 'verified') {
        face.consume(u, req.body.faceToken, 'Đổi mật khẩu cần xác thực khuôn mặt');
    }
    const hash = await bcrypt.hash(password, 10);
    const others = await db.tx(async (c) => {
        await c.query('UPDATE users SET password_hash = $1, password_history = $2, updated_at = now() WHERE id = $3',
            [hash, [u.password_hash, ...u.password_history].slice(0, 2), u.id]);
        // Đăng xuất khỏi tất cả thiết bị, kể cả máy đang dùng
        const r = await c.query(
            'UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL RETURNING id', [u.id]);
        await notify.add(c, u.id, { type: 'system', icon: 'shield', title: 'Đổi mật khẩu thành công',
            body: 'Mật khẩu đăng nhập vừa được thay đổi. Nếu không phải bạn, hãy gọi ngay 1900 1234.' });
        return r.rows.filter((s) => s.id !== req.sessionId).length;
    });
    res.json({ ok: true, otherDevicesLoggedOut: others });
}));

// ---------- Mã PIN ----------

// POST /me/pin/verify — kiểm tra PIN, đúng thì trả pinToken để gửi kèm thao tác thật (xem services/pin.js)
router.post('/pin/verify', wrap(async (req, res) => {
    res.json({ pinToken: await pin.check(req.user, v.str(req.body.pin)) });
}));

// PUT /me/pin — đổi PIN giao dịch. Phải nhập đúng PIN hiện tại (sai vẫn bị tính vào 3 lần khoá), PIN mới không được
// yếu và phải khác PIN cũ. pin.check + pin.consume gọi liền nhau ở đây chỉ để tận dụng phần đếm sai / khoá của check
router.put('/pin', wrap(async (req, res) => {
    const u = req.user;
    const newPin = v.pin(req.body.newPin);
    const weak = v.weakPin(newPin);
    if (weak) throw bad('WEAK_PIN', weak);
    if (u.pin_hash) {
        pin.consume(u, (await pin.check(u, v.str(req.body.currentPin))));
        if (await bcrypt.compare(newPin, u.pin_hash)) throw bad('SAME_PIN', 'Mã PIN mới phải khác mã cũ');
    }
    await db.query('UPDATE users SET pin_hash = $1, pin_failed = 0, pin_locked_until = NULL, updated_at = now() WHERE id = $2',
        [await bcrypt.hash(newPin, 10), u.id]);
    await notify.add(db, u.id, { type: 'system', icon: 'shield', title: 'Đã đổi mã PIN giao dịch',
        body: 'Mã PIN giao dịch vừa được thay đổi. Nếu không phải bạn, hãy gọi ngay 1900 1234.' });
    res.json({ ok: true });
}));

// ---------- Hạn mức ----------

/**
 * Thông tin hạn mức cho màn Hạn mức chuyển tiền: mức mỗi giao dịch, mức ngày tự đặt, mức đang áp dụng thật, đã dùng
 * hôm nay, khoảng được phép đặt, ngưỡng phải quét khuôn mặt.
 */
async function limitsJson(u) {
    const acc = (await db.query('SELECT id FROM accounts WHERE user_id = $1', [u.id])).rows[0];
    return {
        perTransaction: PER_TRANSACTION,
        daily: u.daily_limit,
        effectiveDaily: effectiveDaily(u),
        usedToday: await ledger.usedToday(db, acc.id, startOfTodayVN()),
        minDaily: MIN_DAILY,
        maxDaily: MAX_DAILY,
        faceThreshold: FACE_THRESHOLD,
        ekycStatus: u.ekyc_status
    };
}

// GET /me/limits
router.get('/limits', wrap(async (req, res) => {
    res.json(await limitsJson(req.user));
}));

// PUT /me/limits — đổi hạn mức ngày (cần pinToken): 10–500 triệu, tròn triệu. Tài khoản chưa eKYC vẫn đặt được nhưng
// mức áp dụng thật bị chặn ở 5 triệu (services/limits.js)
router.put('/limits', wrap(async (req, res) => {
    pin.consume(req.user, req.body.pinToken);
    const daily = Number(req.body.daily);
    if (!Number.isSafeInteger(daily) || daily < MIN_DAILY || daily > MAX_DAILY || daily % 1000000 !== 0) {
        throw bad('INVALID_LIMIT', 'Hạn mức ngày từ 10 triệu đến 500 triệu, làm tròn đến triệu');
    }
    await db.query('UPDATE users SET daily_limit = $1, updated_at = now() WHERE id = $2', [daily, req.user.id]);
    res.json(await limitsJson({ ...req.user, daily_limit: daily }));
}));

// ---------- Thiết bị đăng nhập ----------

// GET /me/sessions — các thiết bị đang đăng nhập (phiên chưa thu hồi và chưa hết hạn), đánh dấu máy đang gọi
router.get('/sessions', wrap(async (req, res) => {
    const r = await db.query(
        `SELECT id, device_name, ip, created_at, last_used_at FROM sessions
         WHERE user_id = $1 AND revoked_at IS NULL AND expires_at > now() ORDER BY last_used_at DESC`, [req.user.id]);
    res.json(r.rows.map((s) => ({
        id: s.id, deviceName: s.device_name, ip: s.ip, createdAt: s.created_at,
        lastUsedAt: s.last_used_at, current: s.id === req.sessionId
    })));
}));

// DELETE /me/sessions/:id — đăng xuất từ xa 1 thiết bị. Điều kiện user_id trong câu UPDATE để không ai thu hồi được
// phiên của người khác
router.delete('/sessions/:id', wrap(async (req, res) => {
    const r = await db.query('UPDATE sessions SET revoked_at = now() WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL',
        [req.params.id, req.user.id]);
    if (!r.rowCount) throw notFound('Không tìm thấy phiên đăng nhập');
    res.json({ ok: true });
}));

// eKYC (gửi ảnh CCCD + chân dung, nhân viên duyệt) nằm ở routes/ekyc.js

module.exports = { router, effectiveDaily, PER_TRANSACTION, FACE_THRESHOLD };
