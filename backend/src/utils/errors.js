/** Lỗi trả về cho app: status HTTP + mã lỗi + câu thông báo tiếng Việt. */
class ApiError extends Error {
    constructor(status, code, message, extra) {
        super(message);
        this.status = status;
        this.code = code;
        this.extra = extra;
    }
}

const bad = (code, msg, extra) => new ApiError(400, code, msg, extra);
const unauthorized = (msg = 'Phiên đăng nhập đã hết hạn', code = 'UNAUTHORIZED') => new ApiError(401, code, msg);
const forbidden = (code, msg, extra) => new ApiError(403, code, msg, extra);
const notFound = (msg = 'Không tìm thấy dữ liệu') => new ApiError(404, 'NOT_FOUND', msg);
const conflict = (code, msg) => new ApiError(409, code, msg);
const locked = (code, msg, extra) => new ApiError(423, code, msg, extra);

module.exports = { ApiError, bad, unauthorized, forbidden, notFound, conflict, locked };
