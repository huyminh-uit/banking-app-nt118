/**
 * Bảo mật đăng nhập của nhân viên: mã xác thực 2 bước TOTP (RFC 6238, dùng được với Google/Microsoft Authenticator),
 * chính sách mật khẩu, mã hoá khoá TOTP khi lưu.
 */
const crypto = require('crypto');
const bcrypt = require('bcryptjs');
const config = require('../config');
const { bad } = require('../utils/errors');

const IDLE_MINUTES = 15;          // không thao tác 15 phút thì hết phiên
const SESSION_HOURS = 8;          // 1 phiên tối đa 8 giờ (1 ca làm việc)
const PASSWORD_DAYS = 90;         // mật khẩu hết hạn sau 90 ngày
const PASSWORD_HISTORY = 3;       // không dùng lại 3 mật khẩu gần nhất
const MAX_FAILS = 5;              // sai 5 lần khoá 15 phút
const LOCK_MINUTES = 15;

// ---------- Base32 (khoá TOTP theo chuẩn của các app Authenticator) ----------
const B32 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';

function base32Encode(buf) {
    let bits = '', out = '';
    for (const b of buf) bits += b.toString(2).padStart(8, '0');
    for (let i = 0; i < bits.length; i += 5) out += B32[parseInt(bits.slice(i, i + 5).padEnd(5, '0'), 2)];
    return out;
}

function base32Decode(s) {
    let bits = '';
    for (const ch of s.replace(/=+$/, '').toUpperCase()) {
        const i = B32.indexOf(ch);
        if (i >= 0) bits += i.toString(2).padStart(5, '0');
    }
    const bytes = [];
    for (let i = 0; i + 8 <= bits.length; i += 8) bytes.push(parseInt(bits.slice(i, i + 8), 2));
    return Buffer.from(bytes);
}

// ---------- TOTP ----------
function newSecret() {
    return base32Encode(crypto.randomBytes(20));
}

/** Mã 6 số của bước thời gian `step` (mỗi bước 30 giây). */
function totpAt(secret, step) {
    const msg = Buffer.alloc(8);
    msg.writeBigUInt64BE(BigInt(step));
    const h = crypto.createHmac('sha1', base32Decode(secret)).update(msg).digest();
    const o = h[h.length - 1] & 0x0f;
    const n = ((h[o] & 0x7f) << 24) | (h[o + 1] << 16) | (h[o + 2] << 8) | h[o + 3];
    return String(n % 1000000).padStart(6, '0');
}

function currentStep(now = Date.now()) {
    return Math.floor(now / 30000);
}

/**
 * Kiểm tra mã: chấp nhận lệch 1 bước (đồng hồ điện thoại sai ±30 giây).
 * Trả về bước đã khớp (để chặn dùng lại mã) hoặc 0 nếu sai.
 */
function verifyTotp(secret, code, lastStep = 0) {
    const c = String(code || '').replace(/\s/g, '');
    if (!/^\d{6}$/.test(c)) return 0;
    const now = currentStep();
    for (const step of [now, now - 1, now + 1]) {
        if (step > lastStep && crypto.timingSafeEqual(Buffer.from(totpAt(secret, step)), Buffer.from(c))) return step;
    }
    return 0;
}

function otpauthUrl(username, secret) {
    const label = encodeURIComponent(`Banking App Admin:${username}`);
    return `otpauth://totp/${label}?secret=${secret}&issuer=${encodeURIComponent('Banking App Admin')}&algorithm=SHA1&digits=6&period=30`;
}

// ---------- Mã hoá khoá TOTP khi lưu vào CSDL ----------
const KEY = crypto.createHash('sha256').update('staff-totp:' + config.jwtSecret).digest();

function seal(text) {
    const iv = crypto.randomBytes(12);
    const cipher = crypto.createCipheriv('aes-256-gcm', KEY, iv);
    const enc = Buffer.concat([cipher.update(text, 'utf8'), cipher.final()]);
    return [iv, cipher.getAuthTag(), enc].map((b) => b.toString('base64url')).join('.');
}

function open(sealed) {
    const [iv, tag, enc] = String(sealed).split('.').map((s) => Buffer.from(s, 'base64url'));
    const d = crypto.createDecipheriv('aes-256-gcm', KEY, iv);
    d.setAuthTag(tag);
    return Buffer.concat([d.update(enc), d.final()]).toString('utf8');
}

// ---------- Mật khẩu ----------
function checkPolicy(password, username) {
    const p = typeof password === 'string' ? password : '';
    if (p.length < 10 || p.length > 64 || !/[a-z]/.test(p) || !/[A-Z]/.test(p) || !/\d/.test(p) || !/[^A-Za-z0-9]/.test(p)) {
        throw bad('WEAK_PASSWORD', 'Mật khẩu từ 10 ký tự, gồm chữ hoa, chữ thường, số và ký tự đặc biệt');
    }
    if (username && p.toLowerCase().includes(String(username).toLowerCase())) {
        throw bad('WEAK_PASSWORD', 'Mật khẩu không được chứa tên đăng nhập');
    }
    return p;
}

/** Mật khẩu mới không được trùng mật khẩu hiện tại và các mật khẩu gần đây. */
async function checkNotReused(password, staff) {
    for (const h of [staff.password_hash, ...(staff.password_history || [])]) {
        if (h && await bcrypt.compare(password, h)) {
            throw bad('PASSWORD_REUSED', `Không dùng lại ${PASSWORD_HISTORY} mật khẩu gần nhất`);
        }
    }
}

/** Mật khẩu tạm cấp cho nhân viên mới / khi cấp lại: 14 ký tự ngẫu nhiên, đủ 4 loại ký tự. */
function tempPassword() {
    const sets = ['ABCDEFGHJKLMNPQRSTUVWXYZ', 'abcdefghijkmnpqrstuvwxyz', '23456789', '@#$%&*'];
    const pick = (s) => s[crypto.randomInt(0, s.length)];
    const chars = sets.map(pick);
    const all = sets.join('');
    while (chars.length < 14) chars.push(pick(all));
    for (let i = chars.length - 1; i > 0; i--) {
        const j = crypto.randomInt(0, i + 1);
        [chars[i], chars[j]] = [chars[j], chars[i]];
    }
    return chars.join('');
}

function passwordExpired(staff) {
    if (!staff.password_changed_at) return false;
    return Date.now() - new Date(staff.password_changed_at).getTime() > PASSWORD_DAYS * 86400000;
}

module.exports = {
    IDLE_MINUTES, SESSION_HOURS, PASSWORD_DAYS, PASSWORD_HISTORY, MAX_FAILS, LOCK_MINUTES,
    newSecret, totpAt, currentStep, verifyTotp, otpauthUrl, seal, open,
    checkPolicy, checkNotReused, tempPassword, passwordExpired
};
