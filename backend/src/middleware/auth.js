/**
 * Kiểm tra đăng nhập cho API của khách hàng (app Android). API của nhân viên dùng cơ chế riêng ở admin/staffAuth.js.
 */
const db = require('../db');
const { verify } = require('../utils/tokens');
const { unauthorized, forbidden } = require('../utils/errors');

/**
 * Bắt buộc có access token hợp lệ VÀ phiên còn hoạt động. Gắn req.user (dòng users), req.sessionId.
 * Token JWT tự nó chỉ chứng minh "đã từng đăng nhập". Phải tra thêm bảng sessions thì đăng xuất, đổi mật khẩu, đăng
 * xuất từ xa mới có tác dụng ngay, không phải đợi token hết 15 phút. Đổi lại mỗi request tốn thêm 1 câu SQL.
 * Mã SESSION_REVOKED khác UNAUTHORIZED: app thấy mã này thì biết phiên đã bị thu hồi, khỏi thử đổi token.
 */
async function requireAuth(req, res, next) {
    try {
        const h = req.headers.authorization || '';
        const token = h.startsWith('Bearer ') ? h.slice(7) : null;
        const p = token && verify(token, 'access');
        if (!p) throw unauthorized();

        const r = await db.query(
            `SELECT u.*, s.id AS session_id FROM sessions s JOIN users u ON u.id = s.user_id
             WHERE s.id = $1 AND s.user_id = $2 AND s.revoked_at IS NULL AND s.expires_at > now()`,
            [p.sid, p.sub]);
        if (!r.rows.length) throw unauthorized('Bạn đã đăng xuất hoặc đăng nhập ở thiết bị khác', 'SESSION_REVOKED');
        const user = r.rows[0];
        if (user.status !== 'active') throw forbidden('ACCOUNT_LOCKED', 'Tài khoản đang bị khoá, vui lòng gọi 1900 1234');

        req.user = user;
        req.sessionId = user.session_id;
        next();
    } catch (e) {
        next(e);
    }
}

module.exports = { requireAuth };
