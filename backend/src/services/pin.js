const bcrypt = require('bcryptjs');
const db = require('../db');
const { signAction, verify } = require('../utils/tokens');
const { bad, forbidden, locked } = require('../utils/errors');

const MAX_FAILS = 3;
const LOCK_MINUTES = 30;

// pinToken chỉ dùng được 1 lần: nhớ các jti đã dùng cho tới khi token hết hạn
const used = new Map();
setInterval(() => {
    const now = Date.now();
    for (const [k, exp] of used) if (exp < now) used.delete(k);
}, 60 * 1000).unref();

function lockMessage(until) {
    const mins = Math.max(1, Math.ceil((until.getTime() - Date.now()) / 60000));
    return `Bạn đã nhập sai mã PIN ${MAX_FAILS} lần. Giao dịch tạm khoá, thử lại sau ${mins} phút `
        + 'hoặc gọi tổng đài 1900 1234 để được hỗ trợ.';
}

/** Kiểm tra PIN; sai 3 lần khoá 30 phút. Đúng thì trả pinToken (5 phút, dùng 1 lần). */
async function check(user, pin) {
    if (!user.pin_hash) throw forbidden('PIN_NOT_SET', 'Bạn chưa tạo mã PIN giao dịch');
    if (user.pin_locked_until && user.pin_locked_until > new Date()) {
        throw locked('PIN_LOCKED', lockMessage(user.pin_locked_until), { lockedUntil: user.pin_locked_until });
    }
    const ok = await bcrypt.compare(String(pin || ''), user.pin_hash);
    if (!ok) {
        const r = await db.query(
            `UPDATE users SET pin_failed = pin_failed + 1,
                pin_locked_until = CASE WHEN pin_failed + 1 >= $2 THEN now() + make_interval(mins => $3) END
             WHERE id = $1 RETURNING pin_failed, pin_locked_until`, [user.id, MAX_FAILS, LOCK_MINUTES]);
        const { pin_failed: fails, pin_locked_until: until } = r.rows[0];
        if (fails >= MAX_FAILS) {
            await db.query('UPDATE users SET pin_failed = 0 WHERE id = $1', [user.id]);
            throw locked('PIN_LOCKED', lockMessage(until), { lockedUntil: until });
        }
        throw bad('PIN_WRONG', `Mã PIN không đúng, còn ${MAX_FAILS - fails} lần thử`, { attemptsLeft: MAX_FAILS - fails });
    }
    if (user.pin_failed > 0) await db.query('UPDATE users SET pin_failed = 0 WHERE id = $1', [user.id]);
    return signAction({ typ: 'pin', uid: String(user.id) }, '5m');
}

/** Dùng pinToken cho 1 thao tác. */
function consume(user, token) {
    const p = token && verify(token, 'pin');
    if (!p || p.uid !== String(user.id)) throw forbidden('PIN_REQUIRED', 'Vui lòng xác thực mã PIN lại');
    if (used.has(p.jti)) throw forbidden('PIN_REQUIRED', 'Vui lòng xác thực mã PIN lại');
    used.set(p.jti, p.exp * 1000);
}

module.exports = { check, consume };
