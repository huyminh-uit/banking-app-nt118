/**
 * Gửi email (hiện chỉ dùng cho mã OTP) qua SMTP. Chưa cấu hình SMTP trong .env thì không gửi thật mà in nội dung ra
 * log, để chạy thử trên máy mình vẫn lấy được mã.
 */
const nodemailer = require('nodemailer');
const config = require('../config');

let transporter = null;
if (config.smtp.host && config.smtp.user) {
    transporter = nodemailer.createTransport({
        host: config.smtp.host,
        port: config.smtp.port,
        secure: config.smtp.port === 465,
        auth: { user: config.smtp.user, pass: config.smtp.pass }
    });
}

/** Đang gửi mail thật (true) hay chỉ in log. */
function isReady() {
    return transporter !== null;
}

/** Gửi 1 email HTML. Lỗi gửi sẽ ném ra cho nơi gọi xử lý. */
async function send(to, subject, html) {
    if (!transporter) {
        // Máy dev chưa cấu hình SMTP: in ra log để lập trình viên tự lấy mã
        console.log(`[MAIL] (chưa cấu hình SMTP) to=${to} subject="${subject}"\n${html.replace(/<[^>]+>/g, ' ')}`);
        return;
    }
    await transporter.sendMail({ from: `"Banking App" <${config.smtp.from}>`, to, subject, html });
}

module.exports = { send, isReady };
