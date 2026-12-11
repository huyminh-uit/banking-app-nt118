/**
 * Kiểm tra và làm sạch dữ liệu app gửi lên. Mỗi hàm nhận giá trị thô, trả giá trị đã chuẩn hoá hoặc ném lỗi 400 kèm
 * câu tiếng Việt. Route dùng kiểu: const phone = v.phone(req.body.phone).
 * App có kiểm tra trước rồi, nhưng server không được tin: ai cũng gọi thẳng API bằng Postman được.
 */
const { bad } = require('./errors');

const PHONE = /^0\d{9}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const PIN = /^\d{6}$/;

/** Ép về chuỗi đã cắt khoảng trắng. Không phải chuỗi (null, số, object) thì coi như rỗng. */
function str(v) {
    return typeof v === 'string' ? v.trim() : '';
}

/** Chỉ giữ chữ số: "0901 234 567" → "0901234567". */
function digits(v) {
    return String(v || '').replace(/\D/g, '');
}

/** SĐT Việt Nam 10 số bắt đầu bằng 0. */
function phone(v) {
    const p = digits(v);
    if (!PHONE.test(p)) throw bad('INVALID_PHONE', 'Số điện thoại gồm 10 số, bắt đầu bằng 0');
    return p;
}

/** Email viết thường, tối đa 120 ký tự. */
function email(v) {
    const e = str(v).toLowerCase();
    if (!EMAIL.test(e) || e.length > 120) throw bad('INVALID_EMAIL', 'Email không hợp lệ');
    return e;
}

/** Mật khẩu: ít nhất 8 ký tự, có chữ và số. */
function password(v) {
    const p = typeof v === 'string' ? v : '';
    if (p.length < 8 || p.length > 64 || !/[A-Za-z]/.test(p) || !/\d/.test(p)) {
        throw bad('WEAK_PASSWORD', 'Mật khẩu ít nhất 8 ký tự, có cả chữ và số');
    }
    return p;
}

/** PIN giao dịch đúng 6 chữ số. */
function pin(v) {
    const p = str(v);
    if (!PIN.test(p)) throw bad('INVALID_PIN', 'Mã PIN gồm 6 chữ số');
    return p;
}

/** PIN yếu: 6 số giống nhau hoặc tăng/giảm liên tiếp. */
function weakPin(p) {
    let same = true, up = true, down = true;
    for (let i = 1; i < p.length; i++) {
        const a = p.charCodeAt(i - 1), b = p.charCodeAt(i);
        if (a !== b) same = false;
        if (b !== a + 1) up = false;
        if (b !== a - 1) down = false;
    }
    if (same) return 'Không dùng 6 số giống nhau';
    if (up || down) return 'Không dùng số liên tiếp như 123456';
    return null;
}

/** Họ tên ít nhất 2 từ, gom các khoảng trắng thừa. */
function fullName(v) {
    const n = str(v).replace(/\s+/g, ' ');
    if (n.split(' ').length < 2 || n.length > 100) throw bad('INVALID_NAME', 'Nhập đầy đủ họ và tên');
    return n;
}

/**
 * Số tiền: số nguyên dương. isSafeInteger chặn luôn số lẻ, NaN, chuỗi linh tinh và số lớn quá mức JS tính chính xác.
 */
function amount(v) {
    const a = Number(v);
    if (!Number.isSafeInteger(a) || a <= 0) throw bad('INVALID_AMOUNT', 'Số tiền không hợp lệ');
    return a;
}

/** Nội dung / ghi chú, gom khoảng trắng, giới hạn độ dài. */
function note(v, max = 140) {
    const n = str(v).replace(/\s+/g, ' ');
    if (n.length > max) throw bad('NOTE_TOO_LONG', `Nội dung tối đa ${max} ký tự`);
    return n;
}

module.exports = { str, digits, phone, email, password, pin, weakPin, fullName, amount, note };
