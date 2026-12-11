/**
 * Tạo và kiểm tra các loại token. Backend có 3 loại, đừng nhầm:
 * - access token (JWT, 15 phút): gửi kèm mọi request, chứng minh đã đăng nhập.
 * - refresh token (chuỗi ngẫu nhiên, 30 ngày): đổi lấy access token mới. Không phải JWT, CSDL chỉ lưu bản băm
 * SHA-256.
 * - action token (JWT vài phút, dùng 1 lần): chứng minh vừa qua 1 bước xác thực, gồm pinToken (đúng PIN), verifyToken
 * (đúng OTP), faceToken (đúng khuôn mặt). Trường typ phân biệt các loại, nên token loại này không dùng thay loại kia
 * được.
 */
const crypto = require('crypto');
const jwt = require('jsonwebtoken');
const config = require('../config');

/** Access token ngắn hạn, gửi kèm header Authorization: Bearer ... */
function signAccess(user, sessionId) {
    return jwt.sign({ sub: String(user.id), sid: sessionId, typ: 'access' }, config.jwtSecret,
        { expiresIn: config.accessTtl });
}

/** Token ngắn hạn chứng minh vừa xác thực OTP / PIN xong (dùng 1 lần cho 1 thao tác). */
function signAction(payload, ttl) {
    return jwt.sign({ ...payload, jti: crypto.randomUUID() }, config.jwtSecret, { expiresIn: ttl });
}

/**
 * Kiểm tra chữ ký + hạn + đúng loại. Trả nội dung token, hoặc null nếu có gì sai (không ném lỗi, nơi gọi tự quyết báo
 * lỗi gì).
 */
function verify(token, typ) {
    try {
        const p = jwt.verify(token, config.jwtSecret);
        return p.typ === typ ? p : null;
    } catch (e) {
        return null;
    }
}

/** Chuỗi ngẫu nhiên 48 byte dùng làm refresh token. */
function randomToken() {
    return crypto.randomBytes(48).toString('base64url');
}

/**
 * Băm SHA-256 dạng hex. Dùng cho thứ vốn đã ngẫu nhiên (refresh token, mã OTP ngắn hạn); mật khẩu và PIN thì phải
 * dùng bcrypt.
 */
function sha256(s) {
    return crypto.createHash('sha256').update(s).digest('hex');
}

module.exports = { signAccess, signAction, verify, randomToken, sha256 };
