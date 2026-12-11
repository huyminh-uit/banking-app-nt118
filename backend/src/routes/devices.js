/**
 * API /me/devices: app đăng ký / gỡ FCM token để nhận thông báo đẩy. Token gắn với phiên đăng nhập, nên đăng xuất
 * (hoặc bị thu hồi phiên) là máy đó thôi nhận thông báo.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const { bad } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

// POST /me/devices { token } — app gửi FCM token sau khi đăng nhập / khi token đổi
router.post('/', wrap(async (req, res) => {
    const token = v.str(req.body.token);
    if (token.length < 20 || token.length > 300) throw bad('INVALID_TOKEN', 'Token thiết bị không hợp lệ');
    await db.query(
        `INSERT INTO device_tokens (token, user_id, session_id, platform) VALUES ($1, $2, $3, 'android')
         ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, session_id = EXCLUDED.session_id, updated_at = now()`,
        [token, req.user.id, req.sessionId]);
    res.json({ ok: true });
}));

// DELETE /me/devices { token }
router.delete('/', wrap(async (req, res) => {
    await db.query('DELETE FROM device_tokens WHERE token = $1 AND user_id = $2', [v.str(req.body.token), req.user.id]);
    res.json({ ok: true });
}));

module.exports = { router };
