/**
 * Thông báo đẩy qua Firebase Cloud Messaging (HTTP v1) — nhận được cả khi app đã tắt.
 * Cấu hình trong .env một trong hai:
 *   FIREBASE_SERVICE_ACCOUNT=/home/azureuser/firebase-service-account.json   (đường dẫn file khoá)
 *   FIREBASE_SERVICE_ACCOUNT_JSON={...}                                      (nội dung file, 1 dòng)
 * Chưa cấu hình thì bỏ qua (app vẫn nhận thông báo khi đang mở như trước).
 */
const fs = require('fs');
const jwt = require('jsonwebtoken');
const db = require('../db');

let account = null;
let cachedToken = null; // { value, exp }

/**
 * Đọc khoá Firebase 1 lần rồi nhớ lại. account = null là chưa thử đọc, false là đã thử nhưng không có / hỏng (không
 * thử lại nữa), còn lại là khoá đã đọc được.
 */
function load() {
    if (account !== null) return account;
    try {
        const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON
            || (process.env.FIREBASE_SERVICE_ACCOUNT && fs.readFileSync(process.env.FIREBASE_SERVICE_ACCOUNT, 'utf8'));
        account = raw ? JSON.parse(raw) : false;
    } catch (e) {
        console.error('Không đọc được khoá Firebase:', e.message);
        account = false;
    }
    return account;
}

/** Đã cấu hình Firebase chưa. */
function isReady() {
    return !!load();
}

/** Lấy access token OAuth2 của Google bằng khoá service account (giữ lại ~55 phút). */
async function accessToken() {
    if (cachedToken && cachedToken.exp > Date.now() + 60000) return cachedToken.value;
    const a = load();
    const now = Math.floor(Date.now() / 1000);
    const assertion = jwt.sign({
        iss: a.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600
    }, a.private_key, { algorithm: 'RS256' });
    const r = await fetch('https://oauth2.googleapis.com/token', {
        method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion })
    });
    const j = await r.json();
    if (!r.ok) throw new Error('Google OAuth: ' + (j.error_description || j.error || r.status));
    cachedToken = { value: j.access_token, exp: Date.now() + (j.expires_in || 3600) * 1000 };
    return cachedToken.value;
}

/** Gửi tới 1 thiết bị. Trả về false nếu token không còn dùng được (đã gỡ app...). */
async function sendOne(token, { title, body, data }) {
    const a = load();
    const r = await fetch(`https://fcm.googleapis.com/v1/projects/${a.project_id}/messages:send`, {
        method: 'POST',
        headers: { Authorization: 'Bearer ' + await accessToken(), 'Content-Type': 'application/json' },
        body: JSON.stringify({
            message: {
                token, notification: { title, body },
                data: Object.fromEntries(Object.entries(data || {}).map(([k, val]) => [k, String(val)])),
                android: { priority: 'high', notification: { channel_id: 'balance', sound: 'default' } }
            }
        })
    });
    if (r.ok) return true;
    const j = await r.json().catch(() => ({}));
    const status = j.error && j.error.status;
    if (r.status === 404 || status === 'NOT_FOUND' || status === 'UNREGISTERED' || status === 'INVALID_ARGUMENT') return false;
    throw new Error('FCM: ' + ((j.error && j.error.message) || r.status));
}

/** Gửi tới mọi thiết bị đang đăng nhập của 1 người dùng. */
async function sendToUser(userId, msg) {
    if (!isReady()) return 0;
    const tokens = await db.query('SELECT token FROM device_tokens WHERE user_id = $1', [userId]);
    let sent = 0;
    for (const { token } of tokens.rows) {
        try {
            if (await sendOne(token, msg)) sent++;
            else await db.query('DELETE FROM device_tokens WHERE token = $1', [token]);
        } catch (e) {
            console.error('Gửi thông báo đẩy lỗi:', e.message);
        }
    }
    return sent;
}

/**
 * Gửi các thông báo mới (bảng notifications) chưa đẩy. server.js gọi 3 giây 1 lần.
 * Nhờ cách này các chức năng khác không cần biết gì về Firebase: cứ notify.add() 1 dòng vào bảng notifications là vài
 * giây sau máy khách tự nhận được thông báo đẩy.
 * Đánh dấu pushed_at TRƯỚC khi gửi: nếu gửi lỗi thì chấp nhận mất 1 thông báo đẩy (trong app vẫn còn), còn hơn gửi
 * lặp lại mãi 1 thông báo. Cờ busy để lượt quét sau không chồng lên lượt đang chạy dở.
 */
let busy = false;
async function flush() {
    if (busy) return;
    busy = true;
    try {
        const r = await db.query('SELECT * FROM notifications WHERE pushed_at IS NULL ORDER BY id LIMIT 50');
        for (const n of r.rows) {
            await db.query('UPDATE notifications SET pushed_at = now() WHERE id = $1', [n.id]);
            await sendToUser(n.user_id, { title: n.title, body: n.body, data: { type: n.type, notificationId: n.id, txId: n.tx_id || '' } });
        }
    } catch (e) {
        console.error('Hàng đợi thông báo đẩy lỗi:', e.message);
    } finally {
        busy = false;
    }
}

module.exports = { isReady, sendToUser, flush };
