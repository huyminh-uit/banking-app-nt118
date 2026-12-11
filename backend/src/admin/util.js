/** Hàm dùng chung của các API nhân viên. */
const audit = require('./audit');

/** Đọc ?page=&limit= của request, trả limit / offset cho câu SQL. Trang tính từ 1, mỗi trang tối đa 200 dòng. */
function page(req, def = 20) {
    const limit = Math.min(Math.max(parseInt(req.query.limit, 10) || def, 1), 200);
    const offset = Math.max((parseInt(req.query.page, 10) || 1) - 1, 0) * limit;
    return { limit, offset };
}

/** Ép tham số trên đường dẫn về số nguyên, sai thì ra 0 (sẽ không khớp dòng nào). */
function intParam(v) {
    return parseInt(v, 10) || 0;
}

/** Ngày theo giờ Việt Nam, dạng YYYY-MM-DD. */
function dateOnly(d) {
    if (!d) return null;
    if (typeof d === 'string') return d.slice(0, 10);
    return new Date(d.getTime() + 7 * 3600 * 1000).toISOString().slice(0, 10);
}

/** Hôm nay theo giờ Việt Nam. */
function todayVN() {
    return dateOnly(new Date());
}

// ----- Che dữ liệu cá nhân: nhân viên chỉ thấy đủ để nhận diện, xem đầy đủ phải nêu lý do và bị ghi nhật ký -----
function maskPhone(p) {
    return p && p.length >= 7 ? p.slice(0, 3) + '*'.repeat(p.length - 6) + p.slice(-3) : p;
}

/** huyminh@gmail.com → hu***@gmail.com. */
function maskEmail(e) {
    if (!e || !e.includes('@')) return e;
    const [name, domain] = e.split('@');
    return name.slice(0, 2) + '***@' + domain;
}

/** Số CCCD: giữ 3 số đầu và 3 số cuối. */
function maskId(id) {
    return id && id.length >= 8 ? id.slice(0, 3) + '*'.repeat(id.length - 6) + id.slice(-3) : id;
}

/** Địa chỉ: che số nhà / tên đường, chỉ giữ 2 phần cuối (quận, thành phố). */
function maskAddress(a) {
    if (!a) return a;
    const parts = a.split(',');
    return parts.length > 1 ? '***,' + parts.slice(-2).join(',') : '***';
}

/** Xuất CSV mở được bằng Excel (có BOM để hiện đúng tiếng Việt). */
function sendCsv(res, filename, header, rows) {
    const cell = (v) => {
        const s = v === null || v === undefined ? '' : String(v);
        return /[",\n;]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
    };
    const body = [header, ...rows].map((r) => r.map(cell).join(',')).join('\r\n');
    res.set('Content-Type', 'text/csv; charset=utf-8');
    res.set('Content-Disposition', `attachment; filename="${filename}"`);
    res.send('﻿' + body);
}

/** Ghi nhật ký từ 1 request của nhân viên. */
function log(req, action, target, detail, extra) {
    return audit.write({ staff: req.staff, ip: req.ip }, action, target, detail, extra);
}

module.exports = { page, intParam, dateOnly, todayVN, maskPhone, maskEmail, maskId, maskAddress, sendCsv, log };
