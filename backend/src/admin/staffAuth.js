/**
 * Đăng nhập của nhân viên. Tách hẳn khỏi đăng nhập của khách hàng: bảng riêng (staff, staff_sessions), token loại
 * riêng (typ 'staff'), token của khách không gọi được API nhân viên và ngược lại.
 * Đăng nhập đi nhiều bước, giữa các bước là 1 "vé" tạm (ticket, JWT 10 phút) chứng minh đã qua bước mật khẩu:
 *   mật khẩu đúng → vé → [đổi mật khẩu nếu là lần đầu hoặc quá 90 ngày] → [quét mã QR bật 2FA nếu chưa bật] → nhập mã
 * 6 số của app Authenticator → token phiên làm việc.
 * Vé KHÔNG gọi được API nghiệp vụ nào, chỉ dùng để đi tiếp các bước đăng nhập. Không có đường tắt bỏ qua 2FA.
 * Mỗi nhân viên chỉ có 1 phiên: đăng nhập nơi mới là phiên cũ bị kết thúc. Phiên tự hết sau 15 phút không thao tác
 * hoặc tối đa 8 giờ.
 * Mọi lần đăng nhập, kể cả thất bại, đều ghi vào staff_logins.
 */
const express = require('express');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const rateLimit = require('express-rate-limit');
const db = require('../db');
const config = require('../config');
const v = require('../utils/validate');
const sec = require('./security');
const rbac = require('./rbac');
const audit = require('./audit');
const { signAction, verify } = require('../utils/tokens');
const { bad, unauthorized, forbidden, locked } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

const loginLimiter = rateLimit({ windowMs: 15 * 60 * 1000, limit: 60, standardHeaders: true, legacyHeaders: false,
    message: { error: { code: 'TOO_MANY_REQUESTS', message: 'Đăng nhập quá nhiều lần, thử lại sau ít phút' } } });

/** Thông tin nhân viên trả cho web (không kèm băm mật khẩu, không kèm khoá 2FA). */
function staffJson(s) {
    return {
        id: s.id, username: s.username, fullName: s.full_name, email: s.email, role: s.role, roleName: rbac.ROLES[s.role] || s.role,
        active: s.active, totpEnabled: s.totp_enabled, mustChangePassword: s.must_change_password,
        passwordChangedAt: s.password_changed_at, lockedUntil: s.locked_until && s.locked_until > new Date() ? s.locked_until : null,
        lastLoginAt: s.last_login_at, createdAt: s.created_at
    };
}

/** Chuỗi trình duyệt của request, cắt 200 ký tự để lưu nhật ký. */
function ua(req) {
    return String(req.headers['user-agent'] || '').slice(0, 200);
}

/**
 * Ghi 1 lần thử đăng nhập. result: ok | wrong_password | wrong_totp | locked | inactive | unknown_user. Sai tên đăng
 * nhập cũng ghi (staff_id để trống) để phát hiện dò tài khoản.
 */
function logLogin(req, staff, username, result) {
    return db.query('INSERT INTO staff_logins (staff_id, username, result, ip, user_agent) VALUES ($1,$2,$3,$4,$5)',
        [staff ? staff.id : null, String(username || '').slice(0, 30), result, req.ip, ua(req)]);
}

/** Bước tiếp theo sau khi mật khẩu đúng. */
function nextStep(s) {
    if (s.must_change_password || sec.passwordExpired(s)) return 'password';
    return s.totp_enabled ? 'totp' : 'enroll';
}

/** Vé tạm 10 phút sau khi qua bước mật khẩu. */
const ticketFor = (s) => signAction({ typ: 'staff-pre', sub: String(s.id) }, '10m');

/**
 * Đổi vé lấy lại dòng nhân viên, đồng thời kiểm tra lại tài khoản còn hoạt động và không bị khoá (có thể vừa bị khoá
 * giữa 2 bước).
 */
async function staffFromTicket(ticket) {
    const p = verify(ticket, 'staff-pre');
    if (!p) throw unauthorized('Phiên đăng nhập đã hết hạn, vui lòng nhập lại mật khẩu', 'TICKET_EXPIRED');
    const s = (await db.query('SELECT * FROM staff WHERE id = $1', [p.sub])).rows[0];
    if (!s || !s.active) throw unauthorized('Tài khoản nhân viên đã bị vô hiệu hoá', 'STAFF_INACTIVE');
    if (s.locked_until && s.locked_until > new Date()) throw locked('STAFF_LOCKED', 'Tài khoản đang tạm khoá do nhập sai nhiều lần');
    return s;
}

/** Tăng số lần sai; đủ 5 lần thì khoá 15 phút. */
async function failed(s) {
    await db.query(`UPDATE staff SET login_failed = login_failed + 1,
        locked_until = CASE WHEN login_failed + 1 >= $2 THEN now() + ($3 || ' minutes')::interval ELSE locked_until END WHERE id = $1`,
        [s.id, sec.MAX_FAILS, String(sec.LOCK_MINUTES)]);
    if (s.login_failed + 1 >= sec.MAX_FAILS) {
        await audit.write({ staff: s }, 'STAFF_LOCKED', 'staff:' + s.id, `Sai ${sec.MAX_FAILS} lần liên tiếp, khoá ${sec.LOCK_MINUTES} phút`);
    }
}

// POST /admin/auth/login { username, password } → { ticket, next }. Sai tên, tài khoản bị vô hiệu hay sai mật khẩu
// đều trả cùng 1 câu lỗi, để người ngoài không dò được tên đăng nhập nào có thật. next cho web biết bước kế tiếp:
// password | enroll | totp
router.post('/auth/login', loginLimiter, wrap(async (req, res) => {
    const username = v.str(req.body.username).toLowerCase();
    const password = typeof req.body.password === 'string' ? req.body.password : '';
    const s = (await db.query('SELECT * FROM staff WHERE username = $1', [username])).rows[0];
    const wrong = unauthorized('Tên đăng nhập hoặc mật khẩu không đúng', 'WRONG_CREDENTIALS');
    if (!s) {
        await logLogin(req, null, username, 'unknown_user');
        throw wrong;
    }
    if (!s.active) {
        await logLogin(req, s, username, 'inactive');
        throw wrong;
    }
    if (s.locked_until && s.locked_until > new Date()) {
        await logLogin(req, s, username, 'locked');
        throw locked('STAFF_LOCKED', `Tài khoản tạm khoá đến ${s.locked_until.toLocaleTimeString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })} do nhập sai nhiều lần`);
    }
    if (!(await bcrypt.compare(password, s.password_hash))) {
        await failed(s);
        await logLogin(req, s, username, 'wrong_password');
        throw wrong;
    }
    const next = nextStep(s);
    res.json({ ticket: ticketFor(s), next, reason: next === 'password' ? (s.must_change_password ? 'first_login' : 'expired') : undefined });
}));

// POST /auth/password { ticket, newPassword } — bắt buộc đổi mật khẩu lần đầu / khi hết hạn 90 ngày
router.post('/auth/password', loginLimiter, wrap(async (req, res) => {
    const s = await staffFromTicket(req.body.ticket);
    if (nextStep(s) !== 'password') throw bad('NOT_REQUIRED', 'Tài khoản không cần đổi mật khẩu lúc này');
    const p = sec.checkPolicy(req.body.newPassword, s.username);
    await sec.checkNotReused(p, s);
    const history = [s.password_hash, ...(s.password_history || [])].slice(0, sec.PASSWORD_HISTORY);
    const r = await db.query(`UPDATE staff SET password_hash = $2, password_history = $3, must_change_password = false,
        password_changed_at = now() WHERE id = $1 RETURNING *`, [s.id, await bcrypt.hash(p, 10), history]);
    await audit.write({ staff: s, ip: req.ip }, 'CHANGE_PASSWORD', 'staff:' + s.id, s.must_change_password ? 'Đổi mật khẩu lần đầu' : 'Mật khẩu hết hạn');
    res.json({ ticket: ticketFor(r.rows[0]), next: nextStep(r.rows[0]) });
}));

// POST /auth/totp/setup { ticket } — tạo khoá xác thực 2 bước để quét bằng app Authenticator
router.post('/auth/totp/setup', loginLimiter, wrap(async (req, res) => {
    const s = await staffFromTicket(req.body.ticket);
    if (nextStep(s) !== 'enroll') throw bad('NOT_REQUIRED', 'Tài khoản đã bật xác thực 2 bước');
    const secret = sec.newSecret();
    await db.query('UPDATE staff SET totp_secret = $2 WHERE id = $1', [s.id, sec.seal(secret)]);
    res.json({ secret, otpauthUrl: sec.otpauthUrl(s.username, secret) });
}));

// POST /admin/auth/totp { ticket, code } → { token, staff, permissions } — bước cuối. Mã 6 số đổi mỗi 30 giây;
// totp_last_step nhớ "nhịp" thời gian của mã vừa dùng để cùng 1 mã không dùng lại được (kẻ nhìn trộm mã cũng không
// đăng nhập lần 2 bằng mã đó). Sai mã cũng tính vào 5 lần khoá. Mã đúng thì trong 1 transaction: kết thúc phiên cũ
// (nếu có) và mở phiên mới
router.post('/auth/totp', loginLimiter, wrap(async (req, res) => {
    const s = await staffFromTicket(req.body.ticket);
    if (nextStep(s) === 'password') throw forbidden('PASSWORD_CHANGE_REQUIRED', 'Cần đổi mật khẩu trước');
    if (!s.totp_secret) throw bad('TOTP_NOT_SET', 'Chưa thiết lập xác thực 2 bước');
    const step = sec.verifyTotp(sec.open(s.totp_secret), req.body.code, Number(s.totp_last_step));
    if (!step) {
        await failed(s);
        await logLogin(req, s, s.username, 'wrong_totp');
        throw unauthorized('Mã xác thực không đúng hoặc đã dùng. Hãy đợi mã mới trên app Authenticator.', 'WRONG_TOTP');
    }
    const first = !s.totp_enabled;
    const { sid, staff } = await db.tx(async (c) => {
        const u = await c.query(`UPDATE staff SET totp_enabled = true, totp_last_step = $2, login_failed = 0, locked_until = NULL,
            last_login_at = now() WHERE id = $1 RETURNING *`, [s.id, step]);
        await c.query(`UPDATE staff_sessions SET ended_at = now(), end_reason = 'replaced' WHERE staff_id = $1 AND ended_at IS NULL`, [s.id]);
        const ses = await c.query('INSERT INTO staff_sessions (staff_id, ip, user_agent) VALUES ($1,$2,$3) RETURNING id', [s.id, req.ip, ua(req)]);
        return { sid: ses.rows[0].id, staff: u.rows[0] };
    });
    await logLogin(req, s, s.username, 'ok');
    if (first) await audit.write({ staff: s, ip: req.ip }, 'ENABLE_2FA', 'staff:' + s.id, 'Bật xác thực 2 bước');
    await audit.write({ staff: s, ip: req.ip }, 'LOGIN', 'staff:' + s.id);
    const token = jwt.sign({ sub: String(s.id), typ: 'staff', sid }, config.jwtSecret, { expiresIn: sec.SESSION_HOURS + 'h' });
    res.json({ token, staff: staffJson(staff), permissions: rbac.permissionsOf(staff.role), idleMinutes: sec.IDLE_MINUTES });
}));

/**
 * Kiểm tra phiên làm việc cho mọi API nghiệp vụ, gắn req.staff và req.sessionId. Token hợp lệ chưa đủ: phiên trong
 * staff_sessions phải chưa kết thúc, nhân viên còn hoạt động, và lần thao tác gần nhất chưa quá 15 phút.
 * Tính "không thao tác": mỗi request cập nhật last_seen_at, trừ các request trang tự gửi định kỳ (có header
 * x-background), không thì để mở tab là phiên sống mãi. Chỉ ghi lại last_seen_at khi đã cách lần ghi trước hơn 15
 * giây cho đỡ tốn 1 câu UPDATE mỗi request.
 */
async function requireStaff(req, res, next) {
    try {
        const h = req.headers.authorization || '';
        const p = h.startsWith('Bearer ') ? verify(h.slice(7), 'staff') : null;
        if (!p || !p.sid) throw unauthorized('Phiên làm việc đã hết hạn, vui lòng đăng nhập lại');
        const r = await db.query(`SELECT s.*, ss.id AS sid, ss.ended_at, ss.end_reason, ss.last_seen_at FROM staff_sessions ss
            JOIN staff s ON s.id = ss.staff_id WHERE ss.id = $1`, [p.sid]);
        const s = r.rows[0];
        if (!s) throw unauthorized('Phiên làm việc đã hết hạn, vui lòng đăng nhập lại');
        if (s.ended_at) {
            throw unauthorized(s.end_reason === 'replaced' ? 'Tài khoản vừa đăng nhập ở nơi khác, phiên này đã kết thúc'
                : 'Phiên làm việc đã kết thúc, vui lòng đăng nhập lại', 'SESSION_ENDED');
        }
        if (!s.active) throw unauthorized('Tài khoản nhân viên đã bị vô hiệu hoá', 'STAFF_INACTIVE');
        const idleMs = Date.now() - new Date(s.last_seen_at).getTime();
        if (idleMs > sec.IDLE_MINUTES * 60000) {
            await db.query(`UPDATE staff_sessions SET ended_at = now(), end_reason = 'idle' WHERE id = $1`, [s.sid]);
            throw unauthorized(`Phiên đã hết hạn do không thao tác quá ${sec.IDLE_MINUTES} phút`, 'SESSION_IDLE');
        }
        // Các request tự động của trang (hỏi tin nhắn mới, đếm việc chờ) không tính là "có thao tác"
        if (!req.headers['x-background'] && idleMs > 15000) {
            await db.query('UPDATE staff_sessions SET last_seen_at = now() WHERE id = $1', [s.sid]);
        }
        req.staff = s;
        req.sessionId = s.sid;
        next();
    } catch (e) {
        next(e);
    }
}

const authed = express.Router();

// Các API cần phiên nhưng không thuộc nghiệp vụ nào: đăng xuất, xem thông tin của mình, tự đổi mật khẩu. index.js gắn
// router này SAU requireStaff
authed.post('/auth/logout', wrap(async (req, res) => {
    await db.query(`UPDATE staff_sessions SET ended_at = now(), end_reason = 'logout' WHERE id = $1 AND ended_at IS NULL`, [req.sessionId]);
    await audit.write({ staff: req.staff, ip: req.ip }, 'LOGOUT', 'staff:' + req.staff.id);
    res.json({ ok: true });
}));

authed.get('/me', (req, res) => res.json({
    ...staffJson(req.staff), permissions: rbac.permissionsOf(req.staff.role), idleMinutes: sec.IDLE_MINUTES,
    passwordExpiresAt: req.staff.password_changed_at ? new Date(new Date(req.staff.password_changed_at).getTime() + sec.PASSWORD_DAYS * 86400000) : null
}));

authed.put('/me/password', wrap(async (req, res) => {
    const s = req.staff;
    if (!(await bcrypt.compare(String(req.body.currentPassword || ''), s.password_hash))) throw bad('WRONG_PASSWORD', 'Mật khẩu hiện tại không đúng');
    const p = sec.checkPolicy(req.body.newPassword, s.username);
    await sec.checkNotReused(p, s);
    const history = [s.password_hash, ...(s.password_history || [])].slice(0, sec.PASSWORD_HISTORY);
    await db.query('UPDATE staff SET password_hash = $2, password_history = $3, password_changed_at = now() WHERE id = $1',
        [s.id, await bcrypt.hash(p, 10), history]);
    await audit.write({ staff: s, ip: req.ip }, 'CHANGE_PASSWORD', 'staff:' + s.id, 'Tự đổi mật khẩu');
    res.json({ ok: true });
}));

module.exports = { router, authed, requireStaff, staffJson };
