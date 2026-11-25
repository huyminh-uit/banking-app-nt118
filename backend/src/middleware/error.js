const { ApiError } = require('../utils/errors');

function notFound(req, res) {
    res.status(404).json({ error: { code: 'NOT_FOUND', message: 'Đường dẫn API không tồn tại' } });
}

// eslint-disable-next-line no-unused-vars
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

/** Bọc hàm async để lỗi tự chuyển sang handler. */
const wrap = (fn) => (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);

module.exports = { notFound, handler, wrap };
