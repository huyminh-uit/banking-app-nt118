/**
 * Định dạng dùng chung: tiền, tên không dấu, che email, sinh mã giao dịch, mốc đầu ngày theo giờ Việt Nam.
 */
const crypto = require('crypto');

/** 12450000 -> "12.450.000" */
function money(n) {
    return Number(n).toLocaleString('de-DE');
}

/** "Vương Huy Minh" -> "VUONG HUY MINH" (bỏ dấu, viết hoa như tên in trên tài khoản) */
function upperNoAccent(s) {
    return String(s).normalize('NFD').replace(/[̀-ͯ]/g, '')
        .replace(/đ/g, 'd').replace(/Đ/g, 'D').toUpperCase();
}

/** Viết hoa có dấu: "Vương Huy Minh" -> "VƯƠNG HUY MINH" */
function upperVi(s) {
    return String(s).toLocaleUpperCase('vi-VN');
}

/** "huyminh@gmail.com" -> "hu***@gmail.com" */
function maskEmail(e) {
    const at = e.indexOf('@');
    return e.substring(0, Math.min(2, at)) + '***' + e.substring(at);
}

/** Mã giao dịch dạng FT + yy + ngày trong năm + 6 số ngẫu nhiên, vd FT26314 482913 */
function txCode(prefix = 'FT') {
    const now = new Date();
    const yy = String(now.getFullYear()).slice(2);
    const start = new Date(now.getFullYear(), 0, 0);
    const doy = String(Math.floor((now - start) / 86400000)).padStart(3, '0');
    const rnd = String(crypto.randomInt(0, 1000000)).padStart(6, '0');
    return `${prefix}${yy}${doy}${rnd}`;
}

/** Ngày bắt đầu của hôm nay theo giờ Việt Nam (UTC+7). */
function startOfTodayVN() {
    const now = new Date();
    const vn = new Date(now.getTime() + 7 * 3600 * 1000);
    vn.setUTCHours(0, 0, 0, 0);
    return new Date(vn.getTime() - 7 * 3600 * 1000);
}

module.exports = { money, upperNoAccent, upperVi, maskEmail, txCode, startOfTodayVN };
