/**
 * Nơi duy nhất đổi lỗi thành câu trả lời JSON {error: {code, message}}. Các route cứ throw, không tự res.status(...)
 * cho lỗi.
 */
const { ApiError } = require('../utils/errors');

/** Không route nào khớp. */
function notFound(req, res) {
    res.status(404).json({ error: { code: 'NOT_FOUND', message: 'Đường dẫn API không tồn tại' } });
}

/**
 * Xử lý lỗi chung. Lỗi do mình chủ động throw (ApiError) thì trả đúng mã + câu tiếng Việt cho người dùng. Lỗi upload
 * và lỗi JSON hỏng cũng có câu riêng. Mọi thứ còn lại là lỗi không lường trước: in đầy đủ ra log để mình sửa, còn
 * người dùng chỉ nhận câu chung chung (không lộ chi tiết hệ thống).
 * Phải giữ đủ 4 tham số dù không dùng next: Express nhận ra hàm xử lý lỗi nhờ đếm số tham số.
 */
function handler(err, req, res, next) {
    if (err instanceof ApiError) {
        return res.status(err.status).json({ error: { code: err.code, message: err.message, ...(err.extra || {}) } });
    }
    if (err.name === 'MulterError') {
        const msg = err.code === 'LIMIT_FILE_SIZE' ? 'Ảnh quá lớn (tối đa 6 MB)' : 'Dữ liệu tải lên không hợp lệ';
        return res.status(400).json({ error: { code: 'UPLOAD_' + err.code, message: msg } });
    }
    if (err.type === 'entity.parse.failed') {
        return res.status(400).json({ error: { code: 'BAD_JSON', message: 'Dữ liệu gửi lên không đúng định dạng JSON' } });
    }
    console.error(err);
    res.status(500).json({ error: { code: 'SERVER_ERROR', message: 'Hệ thống đang bận, vui lòng thử lại sau' } });
}

/**
 * Bọc hàm xử lý async của route. Express 4 không tự bắt lỗi của hàm async: thiếu wrap thì 1 lỗi trong route làm
 * request treo tới khi hết giờ thay vì trả lỗi. Nên mọi route async đều viết router.get(..., wrap(async (req, res) =>
 * {...})).
 */
const wrap = (fn) => (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);

module.exports = { notFound, handler, wrap };
