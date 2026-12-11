/** Chương trình ưu đãi: nhân viên nghiệp vụ lập nội dung, kiểm soát viên duyệt thì mới hiện trên app; kết thúc sớm khi cần. */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const promotions = require('../routes/promotions');
const approvals = require('./approvals');
const { can } = require('./rbac');
const { intParam, log } = require('./util');
const { bad, notFound } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

/** Chuỗi có phải ngày hợp lệ dạng YYYY-MM-DD không. */
const isDay = (s) => /^\d{4}-\d{2}-\d{2}$/.test(s || '') && !Number.isNaN(Date.parse(s));

// GET /admin/promotions — mọi chương trình đã phát hành kèm giai đoạn hiện tại (upcoming chưa tới ngày, live đang
// hiện trên app, expired hết hạn, ended bị kết thúc sớm), và các chương trình đang chờ duyệt
router.get('/promotions', can('promotions.view'), wrap(async (req, res) => {
    const today = promotions.todayVN();
    const r = await db.query(`SELECT p.*, m.full_name AS maker_name, k.full_name AS checker_name FROM promotions p
        LEFT JOIN staff m ON m.id = p.created_by LEFT JOIN staff k ON k.id = p.approved_by ORDER BY p.id DESC LIMIT 200`);
    const pending = await db.query(`${approvals.SELECT} WHERE a.type = 'promotion' AND a.status = 'pending' ORDER BY a.id DESC`);
    res.json({
        items: r.rows.map((p) => ({
            ...promotions.json(p), makerName: p.maker_name, checkerName: p.checker_name, endedAt: p.ended_at,
            // đang hiển thị trên app hay không
            live: p.status === 'active' && p.starts_on <= today && p.ends_on >= today,
            phase: p.status === 'ended' ? 'ended' : p.starts_on > today ? 'upcoming' : p.ends_on < today ? 'expired' : 'live'
        })),
        pending: pending.rows.map((a) => approvals.toJson(a, req.staff))
    });
}));

// Lập đề nghị phát hành ưu đãi → chờ kiểm soát viên duyệt nội dung
router.post('/promotions', can('promotions.request'), wrap(async (req, res) => {
    const title = v.str(req.body.title).slice(0, 100);
    const summary = v.str(req.body.summary).slice(0, 160);
    const body = v.str(req.body.body).slice(0, 1500);
    if (title.length < 5 || summary.length < 10 || body.length < 20) throw bad('MISSING_FIELDS', 'Nhập đủ tiêu đề, mô tả ngắn và nội dung chi tiết');
    const category = promotions.CATEGORIES[req.body.category] ? req.body.category : 'other';
    const startsOn = req.body.startsOn, endsOn = req.body.endsOn;
    if (!isDay(startsOn) || !isDay(endsOn)) throw bad('INVALID_DATE', 'Chọn ngày bắt đầu và ngày kết thúc');
    if (endsOn < startsOn) throw bad('INVALID_DATE', 'Ngày kết thúc phải sau ngày bắt đầu');
    if (endsOn < promotions.todayVN()) throw bad('INVALID_DATE', 'Ngày kết thúc đã qua');
    const a = await approvals.create(req, {
        type: 'promotion', level: 'supervisor', summary: `Phát hành ưu đãi "${title}" (${startsOn} → ${endsOn})`,
        payload: { title, summary, body, category, startsOn, endsOn, notify: req.body.notify !== false },
        note: v.str(req.body.note).slice(0, 300) || null
    });
    res.status(201).json({ approvalCode: a.code });
}));

// Kết thúc sớm một chương trình đang chạy (gỡ khỏi app ngay)
router.post('/promotions/:id/end', can('promotions.end'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do kết thúc chương trình');
    const p = (await db.query(`UPDATE promotions SET status = 'ended', ended_by = $2, ended_at = now() WHERE id = $1 AND status = 'active' RETURNING *`,
        [intParam(req.params.id), req.staff.id])).rows[0];
    if (!p) throw notFound('Không tìm thấy chương trình đang chạy');
    await log(req, 'END_PROMOTION', 'promotion:' + p.code, reason, { after: { status: 'ended' } });
    res.json({ ok: true });
}));

module.exports = { router };
