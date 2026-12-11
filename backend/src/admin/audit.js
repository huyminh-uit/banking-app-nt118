/**
 * Nhật ký kiểm toán dạng chuỗi băm: mỗi dòng lưu mã băm của dòng trước nên sửa hoặc xoá bất kỳ dòng nào
 * cũng làm chuỗi gãy và bị phát hiện khi kiểm tra. CSDL có trigger chặn UPDATE/DELETE trên bảng này.
 */
const crypto = require('crypto');
const db = require('../db');

const LOCK_KEY = 770126;   // khoá tư vấn của PostgreSQL: mỗi lúc chỉ 1 dòng được nối vào chuỗi
const GENESIS = '0'.repeat(64);

/**
 * Đưa 1 giá trị (kể cả object lồng nhau) về 1 chuỗi duy nhất, khoá của object được sắp theo thứ tự chữ cái. Cần vì
 * JSON lưu trong PostgreSQL rồi đọc ra có thể đổi thứ tự khoá, mà đổi thứ tự là mã băm ra khác dù nội dung y nguyên.
 */
function canonical(v) {
    if (v === null || v === undefined) return '';
    if (typeof v !== 'object') return String(v);
    if (Array.isArray(v)) return '[' + v.map(canonical).join(',') + ']';
    return '{' + Object.keys(v).sort().map((k) => k + ':' + canonical(v[k])).join(',') + '}';
}

/**
 * Mã băm của 1 dòng nhật ký = SHA-256 của (mã băm dòng trước + mọi trường của dòng này). Đây là mắt xích nối các dòng
 * thành chuỗi: sửa 1 chữ ở dòng nào thì mã băm dòng đó đổi, kéo theo mọi dòng sau nó đều không khớp nữa.
 */
function hashRow(prev, r) {
    const parts = [prev, r.staff_id, r.staff_name, r.role, r.action, r.target, r.detail, canonical(r.before), canonical(r.after), r.ip,
        new Date(r.created_at).toISOString()];
    return crypto.createHash('sha256').update(parts.map((p) => (p === null || p === undefined ? '' : String(p))).join('|')).digest('hex');
}

/** Gắn mã băm cho các dòng có từ trước khi bật chuỗi băm (chạy 1 lần, trigger chỉ cho phép đúng việc này). */
async function sealLegacy(c) {
    const rows = (await c.query('SELECT * FROM audit_logs WHERE hash IS NULL ORDER BY id')).rows;
    if (!rows.length) return;
    const first = await c.query('SELECT hash FROM audit_logs WHERE hash IS NOT NULL AND id < $1 ORDER BY id DESC LIMIT 1', [rows[0].id]);
    let prev = first.rows.length ? first.rows[0].hash : GENESIS;
    for (const r of rows) {
        const h = hashRow(prev, r);
        await c.query('UPDATE audit_logs SET prev_hash = $2, hash = $3 WHERE id = $1', [r.id, prev, h]);
        prev = h;
    }
}

/**
 * Ghi 1 dòng nhật ký.
 * who: { staff, ip } (thường là req) — staff có thể null với sự kiện hệ thống / đăng nhập sai.
 * extra: { before, after } là giá trị trước và sau khi thay đổi.
 * Việc "đọc mã băm dòng cuối → tính mã băm mới → chèn" phải diễn ra lần lượt từng dòng một. Nếu 2 request cùng ghi
 * một lúc, cả 2 sẽ cùng nối vào 1 dòng trước và chuỗi bị rẽ nhánh. pg_advisory_xact_lock là 1 cái khoá theo số tự
 * chọn của PostgreSQL: transaction thứ hai phải đợi transaction thứ nhất xong mới được vào.
 */
async function write(who, action, target, detail, extra = {}) {
    const s = who.staff || {};
    const row = {
        staff_id: s.id || null, staff_name: s.full_name || who.staffName || null, role: s.role || null, action,
        target: target ? String(target).slice(0, 80) : null, detail: detail ? String(detail).slice(0, 1000) : null,
        before: extra.before === undefined ? null : extra.before, after: extra.after === undefined ? null : extra.after,
        ip: who.ip || null, created_at: new Date()
    };
    await db.tx(async (c) => {
        await c.query('SELECT pg_advisory_xact_lock($1)', [LOCK_KEY]);
        await sealLegacy(c);
        const last = await c.query('SELECT hash FROM audit_logs ORDER BY id DESC LIMIT 1');
        const prev = last.rows.length ? last.rows[0].hash : GENESIS;
        await c.query(
            `INSERT INTO audit_logs (staff_id, staff_name, role, action, target, detail, before, after, ip, created_at, prev_hash, hash)
             VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12)`,
            [row.staff_id, row.staff_name, row.role, row.action, row.target, row.detail,
                row.before === null ? null : JSON.stringify(row.before), row.after === null ? null : JSON.stringify(row.after),
                row.ip, row.created_at, prev, hashRow(prev, row)]);
    });
}

/** Đi lại toàn bộ chuỗi, trả về dòng đầu tiên bị sai (nếu có). */
async function verify() {
    const rows = (await db.query('SELECT * FROM audit_logs ORDER BY id')).rows;
    let prev = GENESIS;
    for (const r of rows) {
        if (!r.hash) return { ok: false, total: rows.length, brokenAt: r.id, reason: 'Dòng chưa được niêm phong' };
        if (r.prev_hash !== prev || hashRow(prev, r) !== r.hash) {
            return { ok: false, total: rows.length, brokenAt: r.id, reason: 'Nội dung không khớp mã băm (đã bị sửa hoặc thiếu dòng trước đó)' };
        }
        prev = r.hash;
    }
    return { ok: true, total: rows.length, lastHash: rows.length ? prev : null };
}

/** Dòng nhật ký trả cho web, mã băm chỉ hiện 12 ký tự đầu cho gọn. */
function toJson(a) {
    return {
        id: a.id, staffName: a.staff_name, role: a.role, action: a.action, target: a.target, detail: a.detail,
        before: a.before, after: a.after, ip: a.ip, createdAt: a.created_at, hash: a.hash ? a.hash.slice(0, 12) : null
    };
}

module.exports = { write, verify, toJson };
