/** Quản trị hệ thống: tài khoản nhân viên, lịch sử đăng nhập, nhật ký kiểm toán, tham số hệ thống. */
const express = require('express');
const bcrypt = require('bcryptjs');
const db = require('../db');
const v = require('../utils/validate');
const sec = require('./security');
const rbac = require('./rbac');
const audit = require('./audit');
const params = require('./params');
const approvals = require('./approvals');
const { staffJson } = require('./staffAuth');
const { can } = rbac;
const { page, intParam, sendCsv, log } = require('./util');
const { bad, notFound, conflict } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

// ===================== Nhân viên =====================

// GET /admin/roles — danh sách chức danh và quyền của từng chức danh (cho trang Nhân viên)
router.get('/roles', (req, res) => res.json({
    roles: Object.entries(rbac.ROLES).map(([key, name]) => ({ key, name, permissions: rbac.permissionsOf(key) }))
}));

// GET /admin/staff — danh sách nhân viên, kèm ai đang trực tuyến (có phiên chưa kết thúc và vừa thao tác trong 15
// phút)
router.get('/staff', can('staff.manage'), wrap(async (req, res) => {
    const r = await db.query(`SELECT s.*, (SELECT COUNT(*) FROM staff_sessions x WHERE x.staff_id = s.id AND x.ended_at IS NULL
        AND x.last_seen_at > now() - ($1 || ' minutes')::interval)::int AS online FROM staff s ORDER BY s.id`, [String(sec.IDLE_MINUTES)]);
    res.json({ items: r.rows.map((s) => ({ ...staffJson(s), online: s.online > 0 })) });
}));

// Tạo tài khoản: hệ thống sinh mật khẩu tạm, chỉ hiện 1 lần; nhân viên phải đổi mật khẩu và bật xác thực 2 bước ở lần đăng nhập đầu
router.post('/staff', can('staff.manage'), wrap(async (req, res) => {
    const username = v.str(req.body.username).toLowerCase();
    if (!/^[a-z0-9_.]{3,30}$/.test(username)) throw bad('INVALID_USERNAME', 'Tên đăng nhập 3–30 ký tự: chữ thường, số, dấu chấm, gạch dưới');
    const fullName = v.fullName(req.body.fullName);
    const role = v.str(req.body.role);
    if (!rbac.ROLES[role]) throw bad('INVALID_ROLE', 'Chọn chức danh');
    const email = req.body.email ? v.email(req.body.email) : null;
    const temp = sec.tempPassword();
    let s;
    try {
        s = (await db.query(`INSERT INTO staff (username, full_name, email, role, password_hash, must_change_password)
            VALUES ($1,$2,$3,$4,$5,true) RETURNING *`, [username, fullName, email, role, await bcrypt.hash(temp, 10)])).rows[0];
    } catch (e) {
        if (e.code === '23505') throw conflict('USERNAME_EXISTS', 'Tên đăng nhập đã tồn tại');
        throw e;
    }
    await log(req, 'CREATE_STAFF', 'staff:' + s.id, `${username} – ${rbac.ROLES[role]}`, { after: { username, role, fullName } });
    res.status(201).json({ ...staffJson(s), tempPassword: temp });
}));

/** Nhân viên được nhắc tới trong đường dẫn (/staff/:id). */
async function target(req) {
    const s = (await db.query('SELECT * FROM staff WHERE id = $1', [intParam(req.params.id)])).rows[0];
    if (!s) throw notFound('Không tìm thấy nhân viên');
    return s;
}

/**
 * Kết thúc ngay mọi phiên đang mở của 1 nhân viên (dùng khi vô hiệu hoá, đổi chức danh, đặt lại mật khẩu / 2FA).
 */
const endSessions = (id, reason) => db.query(`UPDATE staff_sessions SET ended_at = now(), end_reason = $2 WHERE staff_id = $1 AND ended_at IS NULL`, [id, reason]);

// Đổi chức danh / vô hiệu hoá: có hiệu lực ngay, phiên đang mở của người đó bị kết thúc
router.patch('/staff/:id', can('staff.manage'), wrap(async (req, res) => {
    const s = await target(req);
    const self = String(s.id) === String(req.staff.id);
    const before = { role: s.role, active: s.active };
    const after = { ...before };
    if (typeof req.body.active === 'boolean') {
        if (self && !req.body.active) throw bad('CANNOT_DISABLE_SELF', 'Không thể tự vô hiệu hoá tài khoản của mình');
        after.active = req.body.active;
    }
    if (req.body.role !== undefined) {
        if (!rbac.ROLES[req.body.role]) throw bad('INVALID_ROLE', 'Chức danh không hợp lệ');
        if (self) throw bad('CANNOT_CHANGE_SELF', 'Không thể tự đổi chức danh của mình');
        after.role = req.body.role;
    }
    if (after.role === before.role && after.active === before.active) throw bad('NOTHING_TO_UPDATE', 'Không có thay đổi');
    // Luôn phải còn ít nhất 1 quản trị hệ thống đang hoạt động
    if (s.role === 'admin' && s.active && (after.role !== 'admin' || !after.active)) {
        const n = (await db.query(`SELECT COUNT(*)::int AS n FROM staff WHERE role = 'admin' AND active AND id <> $1`, [s.id])).rows[0].n;
        if (n === 0) throw bad('LAST_ADMIN', 'Phải còn ít nhất 1 tài khoản quản trị hệ thống đang hoạt động');
    }
    const r = await db.query('UPDATE staff SET role = $2, active = $3 WHERE id = $1 RETURNING *', [s.id, after.role, after.active]);
    await endSessions(s.id, after.active ? 'reset' : 'disabled');
    await log(req, 'UPDATE_STAFF', 'staff:' + s.id, s.username, { before, after });
    res.json(staffJson(r.rows[0]));
}));

// Cấp lại mật khẩu tạm (quên mật khẩu / bị khoá)
router.post('/staff/:id/reset-password', can('staff.manage'), wrap(async (req, res) => {
    const s = await target(req);
    if (String(s.id) === String(req.staff.id)) throw bad('USE_CHANGE_PASSWORD', 'Dùng chức năng Đổi mật khẩu cho tài khoản của chính mình');
    const temp = sec.tempPassword();
    await db.query(`UPDATE staff SET password_hash = $2, password_history = $3, must_change_password = true, login_failed = 0, locked_until = NULL WHERE id = $1`,
        [s.id, await bcrypt.hash(temp, 10), [s.password_hash, ...(s.password_history || [])].slice(0, sec.PASSWORD_HISTORY)]);
    await endSessions(s.id, 'reset');
    await log(req, 'RESET_STAFF_PASSWORD', 'staff:' + s.id, s.username);
    res.json({ tempPassword: temp });
}));

// Đặt lại xác thực 2 bước (mất / đổi điện thoại): lần đăng nhập sau phải quét mã mới
router.post('/staff/:id/reset-2fa', can('staff.manage'), wrap(async (req, res) => {
    const s = await target(req);
    if (String(s.id) === String(req.staff.id)) throw bad('CANNOT_RESET_SELF', 'Không thể tự đặt lại xác thực 2 bước của mình');
    await db.query('UPDATE staff SET totp_secret = NULL, totp_enabled = false, totp_last_step = 0 WHERE id = $1', [s.id]);
    await endSessions(s.id, 'reset');
    await log(req, 'RESET_STAFF_2FA', 'staff:' + s.id, s.username);
    res.json({ ok: true });
}));

// GET /admin/logins?failed=1 — lịch sử đăng nhập của nhân viên, lọc riêng các lần thất bại để soát dấu hiệu dò mật
// khẩu
router.get('/logins', can('logins.view'), wrap(async (req, res) => {
    const { limit, offset } = page(req, 50);
    const where = req.query.failed === '1' ? `WHERE l.result <> 'ok'` : '';
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM staff_logins l ${where}`)).rows[0].n;
    const r = await db.query(`SELECT l.*, s.full_name FROM staff_logins l LEFT JOIN staff s ON s.id = l.staff_id ${where}
        ORDER BY l.id DESC LIMIT ${limit} OFFSET ${offset}`);
    res.json({ items: r.rows.map((l) => ({ id: l.id, username: l.username, fullName: l.full_name, result: l.result, ip: l.ip,
        userAgent: l.user_agent, createdAt: l.created_at })), total });
}));

// ===================== Nhật ký kiểm toán =====================

/** Điều kiện lọc nhật ký (từ khoá, loại thao tác, khoảng ngày), dùng chung cho xem và xuất CSV. */
function auditFilter(req) {
    const params2 = [];
    const where = [];
    const add = (sql, val) => {
        params2.push(val);
        where.push(sql.replace(/\?/g, '$' + params2.length));
    };
    const qs = v.str(req.query.q);
    if (qs) add('(staff_name ILIKE ? OR target ILIKE ? OR detail ILIKE ?)', `%${qs}%`);
    if (req.query.action) add('action = ?', v.str(req.query.action));
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.from || '')) add('created_at >= ?', `${req.query.from}T00:00:00+07:00`);
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.to || '')) add('created_at <= ?', `${req.query.to}T23:59:59.999+07:00`);
    return { params2, w: where.length ? 'WHERE ' + where.join(' AND ') : '' };
}

// GET /admin/audit-logs — xem nhật ký kiểm toán, mới nhất trước
router.get('/audit-logs', can('audit.view'), wrap(async (req, res) => {
    const { limit, offset } = page(req, 30);
    const { params2, w } = auditFilter(req);
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM audit_logs ${w}`, params2)).rows[0].n;
    const r = await db.query(`SELECT * FROM audit_logs ${w} ORDER BY id DESC LIMIT ${limit} OFFSET ${offset}`, params2);
    const actions = (await db.query('SELECT DISTINCT action FROM audit_logs ORDER BY action')).rows.map((x) => x.action);
    res.json({ items: r.rows.map(audit.toJson), total, actions });
}));

// GET /admin/audit-logs/export — tải nhật ký dạng CSV (tối đa 10.000 dòng). Chính việc tải về cũng được ghi thành 1
// dòng nhật ký
router.get('/audit-logs/export', can('audit.view'), wrap(async (req, res) => {
    const { params2, w } = auditFilter(req);
    const r = await db.query(`SELECT * FROM audit_logs ${w} ORDER BY id DESC LIMIT 10000`, params2);
    await log(req, 'EXPORT_AUDIT', null, `${r.rows.length} dòng`);
    sendCsv(res, `nhat-ky-${new Date().toISOString().slice(0, 10)}.csv`,
        ['STT', 'Thời gian', 'Nhân viên', 'Chức danh', 'Thao tác', 'Đối tượng', 'Chi tiết', 'Trước', 'Sau', 'IP', 'Mã băm'],
        r.rows.map((a) => [a.id, new Date(a.created_at).toLocaleString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }), a.staff_name, rbac.ROLES[a.role] || a.role,
            a.action, a.target, a.detail, a.before ? JSON.stringify(a.before) : '', a.after ? JSON.stringify(a.after) : '', a.ip, a.hash]));
}));

// Kiểm tra tính toàn vẹn của chuỗi nhật ký
router.get('/audit-logs/verify', can('audit.view'), wrap(async (req, res) => {
    res.json(await audit.verify());
}));

// ===================== Tham số hệ thống =====================

// GET /admin/params — danh sách tham số, đánh dấu tham số nào đang có đề xuất thay đổi chờ duyệt
router.get('/params', can('params.view'), wrap(async (req, res) => {
    const pending = await db.query(`SELECT payload->>'key' AS key, code FROM approvals WHERE type = 'param_change' AND status = 'pending'`);
    const map = Object.fromEntries(pending.rows.map((p) => [p.key, p.code]));
    res.json({ items: (await params.list()).map((p) => ({ ...p, pendingApproval: map[p.key] || null })), canPropose: rbac.has(req.staff, 'params.propose') });
}));

// Đề nghị đổi tham số → Giám đốc chi nhánh duyệt mới có hiệu lực
router.post('/params/:key', can('params.propose'), wrap(async (req, res) => {
    const def = params.DEFS[req.params.key];
    if (!def) throw notFound('Không có tham số này');
    const value = Number(req.body.value);
    if (!Number.isFinite(value) || value < def.min || value > def.max) throw bad('INVALID_VALUE', `Giá trị phải từ ${def.min} đến ${def.max}`);
    const old = await params.get(req.params.key);
    if (value === old) throw bad('NOTHING_TO_UPDATE', 'Giá trị không thay đổi');
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập lý do thay đổi (ít nhất 10 ký tự)');
    const dup = await db.query(`SELECT 1 FROM approvals WHERE type = 'param_change' AND status = 'pending' AND payload->>'key' = $1`, [req.params.key]);
    if (dup.rows.length) throw conflict('ALREADY_PENDING', 'Tham số này đang có một đề nghị thay đổi chờ duyệt');
    const a = await approvals.create(req, {
        type: 'param_change', level: 'director', note,
        summary: `Đổi tham số "${def.label}": ${old} → ${value} ${def.unit}`, payload: { key: req.params.key, value, old }
    });
    res.status(201).json({ approvalCode: a.code });
}));

module.exports = { router };
