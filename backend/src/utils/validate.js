const { bad } = require('./errors');

const PHONE = /^0\d{9}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const PIN = /^\d{6}$/;

function str(v) {
    return typeof v === 'string' ? v.trim() : '';
}

function digits(v) {
    return String(v || '').replace(/\D/g, '');
}

function phone(v) {
    const p = digits(v);
    if (!PHONE.test(p)) throw bad('INVALID_PHONE', 'Số điện thoại gồm 10 số, bắt đầu bằng 0');
    return p;
}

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

function fullName(v) {
    const n = str(v).replace(/\s+/g, ' ');
    if (n.split(' ').length < 2 || n.length > 100) throw bad('INVALID_NAME', 'Nhập đầy đủ họ và tên');
    return n;
}

function amount(v) {
    const a = Number(v);
    if (!Number.isSafeInteger(a) || a <= 0) throw bad('INVALID_AMOUNT', 'Số tiền không hợp lệ');
    return a;
}

function note(v, max = 140) {
    const n = str(v).replace(/\s+/g, ' ');
    if (n.length > max) throw bad('NOTE_TOO_LONG', `Nội dung tối đa ${max} ký tự`);
    return n;
}

module.exports = { str, digits, phone, email, password, pin, weakPin, fullName, amount, note };
