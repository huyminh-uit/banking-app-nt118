const crypto = require('crypto');
const jwt = require('jsonwebtoken');
const config = require('../config');

/** Access token ngắn hạn, gửi kèm header Authorization: Bearer ... */
function signAccess(user, sessionId) {
    return jwt.sign({ sub: String(user.id), sid: sessionId, typ: 'access' }, config.jwtSecret,
        { expiresIn: config.accessTtl });
}

/** Token ngắn hạn chứng minh vừa xác thực OTP / PIN xong (dùng 1 lần cho 1 thao tác). */
function signAction(payload, ttl) {
    return jwt.sign({ ...payload, jti: crypto.randomUUID() }, config.jwtSecret, { expiresIn: ttl });
}

function verify(token, typ) {
    try {
        const p = jwt.verify(token, config.jwtSecret);
        return p.typ === typ ? p : null;
    } catch (e) {
        return null;
    }
}

function randomToken() {
    return crypto.randomBytes(48).toString('base64url');
}

function sha256(s) {
    return crypto.createHash('sha256').update(s).digest('hex');
}

module.exports = { signAccess, signAction, verify, randomToken, sha256 };
