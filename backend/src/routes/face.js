/**
 * Xác thực khuôn mặt, gồm 2 nhóm API:
 * - POST /face/verify (đã đăng nhập): trước giao dịch trên 10 triệu và trước khi đổi mật khẩu. Khớp thì trả faceToken
 * (5 phút, dùng 1 lần) để gửi kèm lệnh chuyển tiền / lệnh đổi mật khẩu.
 * - POST /auth/face-login (chưa đăng nhập): đăng nhập bằng khuôn mặt trên máy đã từng đăng nhập.
 * App chỉ chụp 1 ảnh rồi gửi lên. Việc so khớp làm hoàn toàn ở server, so với khuôn mặt mẫu lấy từ ảnh chân dung lúc
 * eKYC, nên app không thể tự báo "đã khớp".
 * Kiểm tra người thật (nhìn thẳng, chớp mắt) thì làm ở app bằng ML Kit; server không kiểm tra được ảnh gửi lên có
 * phải chụp lại từ ảnh khác hay không.
 */
const express = require('express');
const rateLimit = require('express-rate-limit');
const db = require('../db');
const v = require('../utils/validate');
const face = require('../services/face');
const uploads = require('../services/uploads');
const { signAction, signAccess, verify, randomToken, sha256 } = require('../utils/tokens');
const { bad, forbidden, unauthorized, ApiError } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

// Mỗi IP tối đa 30 lần thử khuôn mặt trong 15 phút, chặn việc thử hàng loạt ảnh
const limiter = rateLimit({ windowMs: 15 * 60 * 1000, limit: 30, standardHeaders: true, legacyHeaders: false,
    message: { error: { code: 'TOO_MANY_REQUESTS', message: 'Bạn thử xác thực khuôn mặt quá nhiều lần, vui lòng đợi ít phút' } } });

// faceToken dùng 1 lần: nhớ jti đã dùng tới khi hết hạn
const used = new Map();
setInterval(() => {
    const now = Date.now();
    for (const [k, exp] of used) if (exp < now) used.delete(k);
}, 60 * 1000).unref();

/**
 * Dùng faceToken cho 1 thao tác (ném lỗi nếu thiếu / sai / của người khác / đã dùng). Hai nơi gọi: chuyển tiền trên
 * 10 triệu (routes/transfers.js) và đổi mật khẩu (routes/me.js); message là câu báo lỗi riêng của từng nơi.
 */
function consume(user, token, message = 'Giao dịch trên 10 triệu cần xác thực khuôn mặt') {
    const p = token && verify(token, 'face');
    if (!p || p.uid !== String(user.id) || used.has(p.jti)) {
        throw forbidden('FACE_REQUIRED', message);
    }
    used.set(p.jti, p.exp * 1000);
}

/** Lấy vector khuôn mặt từ ảnh gửi lên (ném lỗi dễ hiểu nếu không thấy mặt). */
async function descriptorOf(file) {
    if (!file || !uploads.isJpeg(file.buffer)) throw bad('INVALID_IMAGE', 'Cần ảnh khuôn mặt định dạng JPG');
    let d;
    try {
        d = await face.descriptor(file.buffer);
    } catch (e) {
        console.error('Lỗi nhận diện khuôn mặt:', e.message);
        throw new ApiError(503, 'FACE_SERVICE_UNAVAILABLE', 'Hệ thống nhận diện khuôn mặt đang bận, vui lòng thử lại');
    }
    if (!d) throw bad('NO_FACE', 'Không thấy rõ khuôn mặt, hãy nhìn thẳng vào camera ở nơi đủ sáng');
    return d;
}

/**
 * So với khuôn mặt mẫu của tài khoản. Tài khoản đã xác thực CCCD nhưng chưa có mẫu
 * (tài khoản tạo trước khi có tính năng gửi ảnh) thì lấy lần xác thực đầu tiên làm mẫu.
 */
async function match(user, d) {
    if (!user.face_descriptor) {
        if (user.ekyc_status !== 'verified') throw forbidden('EKYC_REQUIRED', 'Vui lòng xác thực CCCD trước khi dùng khuôn mặt');
        await db.query('UPDATE users SET face_descriptor = $1 WHERE id = $2', [d, user.id]);
        return { distance: 0, enrolled: true };
    }
    const distance = face.distance(user.face_descriptor, d);
    if (distance > face.MATCH_THRESHOLD) {
        throw forbidden('FACE_MISMATCH', 'Khuôn mặt không khớp với chủ tài khoản');
    }
    return { distance, enrolled: false };
}

// ----- Đã đăng nhập: xác thực khuôn mặt trước giao dịch lớn / đổi mật khẩu -----
const router = express.Router();
router.use(requireAuth);

// POST /face/verify (multipart: image) → faceToken dùng 1 lần, hạn 5 phút
router.post('/verify', limiter, uploads.images.single('image'), wrap(async (req, res) => {
    const d = await descriptorOf(req.file);
    const m = await match(req.user, d);
    res.json({ faceToken: signAction({ typ: 'face', uid: String(req.user.id) }, '5m'), enrolled: m.enrolled, score: Number((1 - m.distance).toFixed(3)) });
}));

// ----- Chưa đăng nhập: đăng nhập bằng khuôn mặt trên máy đã từng đăng nhập (có refresh token) -----
const loginRouter = express.Router();

// POST /auth/face-login (multipart: image, refreshToken, deviceName)
loginRouter.post('/face-login', limiter, uploads.images.single('image'), wrap(async (req, res) => {
    const token = v.str(req.body.refreshToken);
    if (!token) throw unauthorized();
    const r = await db.query(
        `SELECT s.id AS session_id, u.* FROM sessions s JOIN users u ON u.id = s.user_id
         WHERE s.refresh_hash = $1 AND s.revoked_at IS NULL AND s.expires_at > now()`, [sha256(token)]);
    if (!r.rows.length) throw unauthorized('Phiên đăng nhập trên máy này đã hết hạn, vui lòng đăng nhập bằng mật khẩu', 'SESSION_EXPIRED');
    const user = r.rows[0];
    if (user.status !== 'active') throw forbidden('ACCOUNT_LOCKED', 'Tài khoản đang bị khoá, vui lòng gọi 1900 1234');
    if (!user.face_descriptor && user.ekyc_status !== 'verified') {
        throw forbidden('FACE_NOT_ENROLLED', 'Tài khoản chưa có khuôn mặt mẫu, vui lòng đăng nhập bằng mật khẩu');
    }
    await match(user, await descriptorOf(req.file));
    const fresh = randomToken();
    await db.query('UPDATE sessions SET refresh_hash = $1, last_used_at = now(), ip = $2 WHERE id = $3',
        [sha256(fresh), req.ip, user.session_id]);
    res.json({ accessToken: signAccess(user, user.session_id), refreshToken: fresh, sessionId: user.session_id });
}));

module.exports = { router, loginRouter, consume };
