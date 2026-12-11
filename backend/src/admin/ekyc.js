/** Duyệt hồ sơ định danh điện tử (eKYC): đối chiếu ảnh CCCD, ảnh chân dung với thông tin khách khai. */
const express = require('express');
const fs = require('fs');
const db = require('../db');
const v = require('../utils/validate');
const notify = require('../services/notify');
const uploads = require('../services/uploads');
const { can } = require('./rbac');
const { intParam, dateOnly, maskPhone, log } = require('./util');
const { money } = require('../utils/format');
const { bad, notFound, conflict } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use('/ekyc', can('ekyc.review'));

/** Hồ sơ eKYC trả cho web. Số CCCD để nguyên vì người duyệt phải đối chiếu với ảnh; SĐT thì che. */
function row(e) {
    return {
        id: e.id, userId: e.user_id, fullName: e.full_name, phone: maskPhone(e.phone), idNumber: e.id_number, dob: dateOnly(e.dob),
        gender: e.gender, idIssued: dateOnly(e.id_issued), address: e.address, faceCheck: e.face_check, status: e.status,
        reason: e.reason, reviewedBy: e.reviewer, reviewedAt: e.reviewed_at, createdAt: e.created_at, accountName: e.account_name
    };
}

const SELECT = `SELECT e.*, u.phone, u.full_name AS account_name, s.full_name AS reviewer FROM ekyc_requests e
    JOIN users u ON u.id = e.user_id LEFT JOIN staff s ON s.id = e.reviewed_by`;

// GET /admin/ekyc?status= — hàng chờ duyệt (cũ trước) hoặc hồ sơ đã xử lý (mới trước)
router.get('/ekyc', wrap(async (req, res) => {
    const status = ['pending', 'approved', 'rejected'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`${SELECT} WHERE e.status = $1 ORDER BY e.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 200`, [status]);
    res.json({ items: r.rows.map(row) });
}));

// GET /admin/ekyc/:id — chi tiết 1 hồ sơ, kèm cảnh báo trùng số CCCD với tài khoản khác và số lần khách đã gửi hồ sơ
router.get('/ekyc/:id', wrap(async (req, res) => {
    const e = (await db.query(`${SELECT} WHERE e.id = $1`, [intParam(req.params.id)])).rows[0];
    if (!e) throw notFound('Không tìm thấy hồ sơ');
    // Trùng số CCCD với tài khoản khác là dấu hiệu mạo danh: báo trước cho người duyệt
    const dup = await db.query('SELECT id, full_name FROM users WHERE id_number = $1 AND id <> $2', [e.id_number, e.user_id]);
    const tries = await db.query('SELECT COUNT(*)::int AS n FROM ekyc_requests WHERE user_id = $1', [e.user_id]);
    res.json({ ...row(e), duplicateOf: dup.rows[0] ? { id: dup.rows[0].id, fullName: dup.rows[0].full_name } : null, attempts: tries.rows[0].n });
}));

// Ảnh giấy tờ: chỉ người có quyền duyệt eKYC xem được, không lưu cache
router.get('/ekyc/:id/image/:kind', wrap(async (req, res) => {
    const col = { front: 'front_path', back: 'back_path', selfie: 'selfie_path' }[req.params.kind];
    if (!col) throw notFound();
    const r = await db.query(`SELECT ${col} AS p FROM ekyc_requests WHERE id = $1`, [intParam(req.params.id)]);
    if (!r.rows.length) throw notFound('Không tìm thấy ảnh');
    const file = uploads.resolve(r.rows[0].p);
    if (!fs.existsSync(file)) throw notFound('Ảnh không còn trên máy chủ');
    res.set('Cache-Control', 'private, no-store');
    res.sendFile(file);
}));

// POST /admin/ekyc/:id/approve — duyệt. Trong 1 transaction: khoá hồ sơ, kiểm tra lại trùng CCCD, chép thông tin giấy
// tờ từ hồ sơ sang bảng users, đặt ekyc_status = verified và lưu vector khuôn mặt của ảnh chân dung làm mẫu so khớp
// (từ đây khách dùng được xác thực khuôn mặt). eKYC do 1 người duyệt, không qua duyệt 2 lớp
router.post('/ekyc/:id/approve', wrap(async (req, res) => {
    const id = intParam(req.params.id);
    const e = await db.tx(async (c) => {
        const r = (await c.query('SELECT * FROM ekyc_requests WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!r) throw notFound('Không tìm thấy hồ sơ');
        if (r.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
        const dup = await c.query('SELECT 1 FROM users WHERE id_number = $1 AND id <> $2', [r.id_number, r.user_id]);
        if (dup.rows.length) throw conflict('ID_EXISTS', 'Số CCCD đã được dùng cho tài khoản khác');
        await c.query(`UPDATE ekyc_requests SET status = 'approved', reviewed_by = $2, reviewed_at = now() WHERE id = $1`, [id, req.staff.id]);
        const u = (await c.query(`UPDATE users SET id_number = $2, dob = $3, gender = $4, id_issued = $5, address = $6, ekyc_status = 'verified',
            face_descriptor = COALESCE($7, face_descriptor), updated_at = now() WHERE id = $1 RETURNING *`,
            [r.user_id, r.id_number, r.dob, r.gender, r.id_issued, r.address, r.face_descriptor])).rows[0];
        await notify.add(c, r.user_id, { type: 'system', icon: 'shield', title: 'Xác thực CCCD thành công',
            body: `Hạn mức chuyển tiền đã được nâng lên ${money(u.daily_limit)} VND/ngày. Bạn có thể mở thẻ quốc tế, vay và dùng xác thực khuôn mặt.` });
        return r;
    });
    await log(req, 'APPROVE_EKYC', 'ekyc:' + id, `Khách hàng #${e.user_id}`, { before: { ekycStatus: 'pending' }, after: { ekycStatus: 'verified' } });
    res.json({ ok: true });
}));

// POST /admin/ekyc/:id/reject — từ chối, bắt buộc có lý do (khách thấy lý do này trong app và được gửi lại hồ sơ mới)
router.post('/ekyc/:id/reject', wrap(async (req, res) => {
    const id = intParam(req.params.id);
    const reason = v.str(req.body.reason).slice(0, 300);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do từ chối để khách hàng biết cần bổ sung gì');
    const e = await db.tx(async (c) => {
        const r = (await c.query('SELECT * FROM ekyc_requests WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!r) throw notFound('Không tìm thấy hồ sơ');
        if (r.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
        await c.query(`UPDATE ekyc_requests SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now() WHERE id = $1`, [id, reason, req.staff.id]);
        await c.query(`UPDATE users SET ekyc_status = 'rejected', updated_at = now() WHERE id = $1 AND ekyc_status = 'pending'`, [r.user_id]);
        await notify.add(c, r.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ xác thực CCCD chưa được duyệt',
            body: `Lý do: ${reason}. Vui lòng chụp lại và gửi hồ sơ mới.` });
        return r;
    });
    await log(req, 'REJECT_EKYC', 'ekyc:' + id, `Khách hàng #${e.user_id} – ${reason}`);
    res.json({ ok: true });
}));

module.exports = { router };
