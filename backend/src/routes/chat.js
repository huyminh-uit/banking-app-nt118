const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const uploads = require('../services/uploads');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const WELCOME = 'Chào bạn, Banking App có thể giúp gì cho bạn? Nhân viên sẽ phản hồi trong ít phút (8:00–22:00 hằng ngày).';

function msgJson(m) {
    return { id: m.id, sender: m.sender, staffName: m.staff_name, body: m.body, hasImage: !!m.image_path, createdAt: m.created_at };
}

/** Tạo cuộc trò chuyện (kèm lời chào) nếu chưa có. */
async function ensureThread(userId) {
    const r = await db.query('INSERT INTO chat_threads (user_id) VALUES ($1) ON CONFLICT DO NOTHING RETURNING user_id', [userId]);
    if (r.rows.length) {
        await db.query(`INSERT INTO chat_messages (user_id, sender, body) VALUES ($1, 'system', $2)`, [userId, WELCOME]);
    }
}

// GET /chat/messages?after=<id> — tin nhắn (app hỏi định kỳ khi đang mở màn chat)
router.get('/messages', wrap(async (req, res) => {
    await ensureThread(req.user.id);
    const after = parseInt(req.query.after, 10) || 0;
    const r = await db.query(
        `SELECT * FROM (SELECT * FROM chat_messages WHERE user_id = $1 AND id > $2 ORDER BY id DESC LIMIT 100) x ORDER BY id`,
        [req.user.id, after]);
    await db.query('UPDATE chat_threads SET unread_user = 0 WHERE user_id = $1', [req.user.id]);
    const t = (await db.query('SELECT status FROM chat_threads WHERE user_id = $1', [req.user.id])).rows[0];
    res.json({ items: r.rows.map(msgJson), status: t.status });
}));

// POST /chat/messages { body }
router.post('/messages', wrap(async (req, res) => {
    const body = v.str(req.body.body).replace(/\s+/g, ' ');
    if (!body) throw bad('EMPTY_MESSAGE', 'Nhập nội dung tin nhắn');
    if (body.length > 1000) throw bad('MESSAGE_TOO_LONG', 'Tin nhắn tối đa 1000 ký tự');
    await ensureThread(req.user.id);
    const m = await db.tx(async (c) => {
        const r = await c.query(`INSERT INTO chat_messages (user_id, sender, body) VALUES ($1, 'user', $2) RETURNING *`, [req.user.id, body]);
        // Khách nhắn lại thì mở lại cuộc trò chuyện đã đóng
        await c.query(`UPDATE chat_threads SET status = 'open', last_message_at = now(), unread_staff = unread_staff + 1 WHERE user_id = $1`,
            [req.user.id]);
        return r.rows[0];
    });
    res.status(201).json(msgJson(m));
}));

// POST /chat/images (multipart: image) — gửi ảnh chụp màn hình / biên lai cho nhân viên
router.post('/images', uploads.images.single('image'), wrap(async (req, res) => {
    const f = req.file;
    if (!f || !uploads.isImage(f.buffer)) throw bad('INVALID_IMAGE', 'Ảnh phải là JPG hoặc PNG');
    await ensureThread(req.user.id);
    const rel = uploads.save(`chat/${req.user.id}`, f.buffer, uploads.isJpeg(f.buffer) ? 'jpg' : 'png');
    const m = await db.tx(async (c) => {
        const r = await c.query(`INSERT INTO chat_messages (user_id, sender, body, image_path) VALUES ($1, 'user', '[Hình ảnh]', $2) RETURNING *`,
            [req.user.id, rel]);
        await c.query(`UPDATE chat_threads SET status = 'open', last_message_at = now(), unread_staff = unread_staff + 1 WHERE user_id = $1`,
            [req.user.id]);
        return r.rows[0];
    });
    res.status(201).json(msgJson(m));
}));

// GET /chat/messages/:id/image — xem lại ảnh mình đã gửi
router.get('/messages/:id/image', wrap(async (req, res) => {
    const r = await db.query('SELECT image_path FROM chat_messages WHERE id = $1 AND user_id = $2', [parseInt(req.params.id, 10) || 0, req.user.id]);
    if (!r.rows.length || !r.rows[0].image_path) throw notFound('Không tìm thấy ảnh');
    res.set('Cache-Control', 'private, max-age=86400');
    res.sendFile(uploads.resolve(r.rows[0].image_path));
}));

module.exports = { router, msgJson };
