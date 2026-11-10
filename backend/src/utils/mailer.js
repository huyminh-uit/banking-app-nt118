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

function isReady() {
    return transporter !== null;
}

async function send(to, subject, html) {
    if (!transporter) {
        // Máy dev chưa cấu hình SMTP: in ra log để lập trình viên tự lấy mã
        console.log(`[MAIL] (chưa cấu hình SMTP) to=${to} subject="${subject}"\n${html.replace(/<[^>]+>/g, ' ')}`);
        return;
    }
    await transporter.sendMail({ from: `"Banking App" <${config.smtp.from}>`, to, subject, html });
}

module.exports = { send, isReady };
