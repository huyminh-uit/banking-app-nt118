/**
 * Mã OTP 6 số gửi qua email. Dùng cho đăng ký, quên / đổi mật khẩu, đổi email / SĐT và xác nhận thao tác quan trọng
 * (ký hợp đồng vay, liên kết ví).
 * Luồng: send() tạo mã, lưu BẢN BĂM vào bảng otp_codes (lộ CSDL cũng không đọc được mã), gửi mail, trả otpId → app
 * gửi otpId + mã người dùng nhập → verify() → verifyToken (JWT 10 phút) → app gửi verifyToken kèm API bước tiếp theo.
 * verifyToken mang theo purpose và payload, nên token xin để đổi email không dùng để đặt lại mật khẩu được, và email
 * mới là cái đã khai lúc xin mã chứ không phải cái app gửi lại ở bước cuối.
 */
const crypto = require('crypto');
const db = require('../db');
const mailer = require('../utils/mailer');
const { sha256, signAction } = require('../utils/tokens');
const { maskEmail } = require('../utils/format');
const { bad, ApiError } = require('../utils/errors');

const TTL_SECONDS = 300;        // mã có hiệu lực 5 phút
const RESEND_SECONDS = 60;      // 60 giây mới được gửi lại
const MAX_ATTEMPTS = 5;

const SUBJECTS = {
    register: 'Mã xác thực mở tài khoản',
    reset_password: 'Mã xác thực đặt lại mật khẩu',
    change_password: 'Mã xác thực đổi mật khẩu',
    change_email: 'Mã xác thực đổi email',
    change_phone: 'Mã xác thực đổi số điện thoại',
    confirm: 'Mã xác thực giao dịch'
};

/**
 * Tạo và gửi mã OTP 6 số tới email.
 * payload: dữ liệu đi kèm (vd email/sđt mới) để bước sau dùng lại, không tin dữ liệu app gửi lần 2.
 */
async function send({ purpose, email, userId = null, payload = {} }) {
    const recent = await db.query(
        `SELECT created_at FROM otp_codes WHERE target = $1 AND purpose = $2
         ORDER BY created_at DESC LIMIT 1`, [email, purpose]);
    if (recent.rows.length) {
        const wait = RESEND_SECONDS - Math.floor((Date.now() - recent.rows[0].created_at.getTime()) / 1000);
        if (wait > 0) throw new ApiError(429, 'OTP_TOO_SOON', `Vui lòng đợi ${wait} giây để gửi lại mã`, { wait });
    }

    const code = String(crypto.randomInt(0, 1000000)).padStart(6, '0');
    const r = await db.query(
        `INSERT INTO otp_codes (purpose, target, user_id, payload, code_hash, expires_at)
         VALUES ($1, $2, $3, $4, $5, now() + make_interval(secs => $6)) RETURNING id`,
        [purpose, email, userId, payload, sha256(code), TTL_SECONDS]);

    const html = `<div style="font-family:Arial,sans-serif;font-size:15px;color:#222">
        <p>Mã xác thực Banking App của bạn là:</p>
        <p style="font-size:28px;font-weight:bold;letter-spacing:6px;color:#E91E63">${code}</p>
        <p>Mã có hiệu lực trong 5 phút. Tuyệt đối không cung cấp mã này cho bất kỳ ai,
        kể cả nhân viên ngân hàng.</p></div>`;
    await mailer.send(email, SUBJECTS[purpose] || 'Mã xác thực', html);

    return { otpId: r.rows[0].id, target: maskEmail(email), expiresIn: TTL_SECONDS, resendIn: RESEND_SECONDS };
}

/** Kiểm tra mã. Đúng thì trả về verifyToken (10 phút) để gọi API bước tiếp theo. */
async function verify(otpId, code) {
    if (!/^[0-9a-f-]{36}$/i.test(String(otpId || ''))) throw bad('OTP_INVALID', 'Mã OTP không hợp lệ');
    const r = await db.query('SELECT * FROM otp_codes WHERE id = $1', [otpId]);
    const otp = r.rows[0];
    if (!otp || otp.used_at) throw bad('OTP_INVALID', 'Mã OTP không hợp lệ, vui lòng yêu cầu mã mới');
    if (otp.expires_at < new Date()) throw bad('OTP_EXPIRED', 'Mã OTP đã hết hạn, vui lòng yêu cầu mã mới');
    if (otp.attempts >= MAX_ATTEMPTS) throw bad('OTP_TOO_MANY', 'Nhập sai quá nhiều lần, vui lòng yêu cầu mã mới');

    if (sha256(String(code || '')) !== otp.code_hash) {
        await db.query('UPDATE otp_codes SET attempts = attempts + 1 WHERE id = $1', [otpId]);
        const left = MAX_ATTEMPTS - otp.attempts - 1;
        if (left <= 0) throw bad('OTP_TOO_MANY', 'Nhập sai quá nhiều lần, vui lòng yêu cầu mã mới');
        throw bad('OTP_WRONG', `Mã OTP không đúng, còn ${left} lần thử`, { attemptsLeft: left });
    }

    await db.query('UPDATE otp_codes SET used_at = now() WHERE id = $1', [otpId]);
    const verifyToken = signAction({
        typ: 'otp', purpose: otp.purpose, target: otp.target,
        uid: otp.user_id ? String(otp.user_id) : null, payload: otp.payload
    }, '10m');
    return { verifyToken, purpose: otp.purpose };
}

module.exports = { send, verify };
