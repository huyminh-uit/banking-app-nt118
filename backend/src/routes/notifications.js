/**
 * API /notifications: danh sách thông báo trong app, hỏi thông báo mới, đánh dấu đã đọc. Thông báo do các chức năng
 * khác tạo qua services/notify.js.
 */
const express = require('express');
const db = require('../db');
const { notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** Thông báo trả cho app. */
const json = (n) => ({
    id: n.id, type: n.type, title: n.title, body: n.body, icon: n.icon,
    txId: n.tx_id, read: !!n.read_at, createdAt: n.created_at
});

// GET /notifications?type=&limit= — danh sách mới nhất trước, kèm tổng số chưa đọc
router.get('/', wrap(async (req, res) => {
    const limit = Math.min(parseInt(req.query.limit, 10) || 50, 200);
    const params = [req.user.id];
    let where = 'user_id = $1';
    if (['tx', 'promo', 'system'].includes(req.query.type)) {
        params.push(req.query.type);
        where += ' AND type = $2';
    }
    const r = await db.query(`SELECT * FROM notifications WHERE ${where} ORDER BY id DESC LIMIT ${limit}`, params);
    const unread = await db.query('SELECT COUNT(*)::int AS n FROM notifications WHERE user_id = $1 AND read_at IS NULL', [req.user.id]);
    res.json({ items: r.rows.map(json), unread: unread.rows[0].n });
}));

/** Thông báo mới hơn id cho trước (app hỏi định kỳ để báo tiền về). */
router.get('/since/:id', wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM notifications WHERE user_id = $1 AND id > $2 ORDER BY id LIMIT 20',
        [req.user.id, parseInt(req.params.id, 10) || 0]);
    res.json(r.rows.map(json));
}));

// POST /notifications/read-all. Phải khai báo TRƯỚC route /:id/read bên dưới, không thì Express hiểu "read-all" là 1
// id
router.post('/read-all', wrap(async (req, res) => {
    await db.query('UPDATE notifications SET read_at = now() WHERE user_id = $1 AND read_at IS NULL', [req.user.id]);
    res.json({ ok: true });
}));

// POST /notifications/:id/read — đánh dấu đã đọc 1 thông báo (đọc rồi thì giữ nguyên giờ đọc cũ)
router.post('/:id/read', wrap(async (req, res) => {
    const r = await db.query('UPDATE notifications SET read_at = COALESCE(read_at, now()) WHERE id = $1 AND user_id = $2',
        [parseInt(req.params.id, 10) || 0, req.user.id]);
    if (!r.rowCount) throw notFound('Không tìm thấy thông báo');
    res.json({ ok: true });
}));

module.exports = { router };
