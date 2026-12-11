/**
 * API /chat (phía khách hàng): nhắn tin với nhân viên hỗ trợ. Mỗi khách có đúng 1 cuộc trò chuyện (chat_threads), tin
 * nhắn nằm trong chat_messages. Nhân viên trả lời trên web nội bộ (admin/ops.js).
 * Không dùng WebSocket: app đang mở màn chat thì vài giây hỏi tin mới 1 lần (GET /chat/messages?after=<id tin cuối>).
 * Đơn giản, đủ dùng cho quy mô đồ án.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const uploads = require('../services/uploads');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const HANDOFF = 'Yêu cầu gặp nhân viên (chuyển từ Trợ lý AI).';
const WELCOME = 'Chào bạn, Banking App có thể giúp gì cho bạn? Nhân viên sẽ phản hồi trong ít phút (8:00–22:00 hằng ngày).';

/** Tin nhắn trả cho app. sender: user | staff | system. Ảnh không gửi kèm ở đây, app tải riêng theo id tin nhắn. */
function msgJson(m) {
    return { id: m.id, sender: m.sender, staffName: m.staff_name, body: m.body, hasImage: !!m.image_path, createdAt: m.created_at };
}

/** Bỏ dấu + viết thường, để dò từ khoá trong câu khách gõ ("Nhân viên" và "nhan vien" coi như nhau). */
const plain = (s) => String(s).normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'D').toLowerCase();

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

// POST /chat/handoff — khách bấm "Gặp nhân viên" trong khung chat với Trợ lý AI. Chỉ mở màn chat thôi thì nhân viên
// chưa biết gì (hội thoại chỉ nổi lên web nội bộ khi khách gửi tin), nên app gọi API này trước khi mở màn chat:
// ghi 1 dòng hệ thống vào hội thoại và tăng unread_staff, nhờ đó mục "Hỗ trợ trực tuyến" trên web nội bộ hiện số
// chờ và hội thoại lên đầu danh sách. Dòng đó kèm câu khách hỏi trợ lý gần nhất (lấy từ assistant_logs trong 30 phút
// gần đây, không nhận từ app) để nhân viên biết khách đang cần gì, khách không phải gõ lại. Khách cũng thấy dòng này.
// Bỏ qua những câu chỉ là lời xin gặp nhân viên ("cho mình gặp nhân viên"): ghi lại câu đó thì nhân viên không biết
// thêm được gì, nên lùi về câu hỏi trước nó (xét 5 câu gần nhất).
// Bấm lại khi dòng yêu cầu vẫn là tin cuối cùng thì không ghi thêm.
router.post('/handoff', wrap(async (req, res) => {
    const uid = req.user.id;
    await ensureThread(uid);
    const last = (await db.query('SELECT sender, body FROM chat_messages WHERE user_id = $1 ORDER BY id DESC LIMIT 1', [uid])).rows[0];
    if (last && last.sender === 'system' && last.body.startsWith(HANDOFF)) return res.json({ ok: true, repeated: true });
    const recent = (await db.query(`SELECT question FROM assistant_logs WHERE user_id = $1 AND created_at > now() - interval '30 minutes'
        ORDER BY id DESC LIMIT 5`, [uid])).rows;
    const asked = recent.find((l) => !/nhan vien|tong dai|nguoi that/.test(plain(l.question)));
    const body = HANDOFF + (asked ? ` Câu hỏi gần nhất với trợ lý: "${asked.question.slice(0, 300)}"` : '');
    await db.tx(async (c) => {
        await c.query(`INSERT INTO chat_messages (user_id, sender, body) VALUES ($1, 'system', $2)`, [uid, body]);
        await c.query(`UPDATE chat_threads SET status = 'open', last_message_at = now(), unread_staff = unread_staff + 1 WHERE user_id = $1`, [uid]);
    });
    return res.status(201).json({ ok: true });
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
