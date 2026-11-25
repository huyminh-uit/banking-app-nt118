// Cứu hộ tài khoản nhân viên khi không còn ai đăng nhập được (vd quản trị hệ thống duy nhất mất điện thoại / quên mật khẩu).
// Chạy trực tiếp trên máy chủ:  node scripts/reset-staff.js <tên đăng nhập>
// Kết quả: cấp mật khẩu tạm mới, xoá xác thực 2 bước, gỡ khoá, kết thúc phiên đang mở. Việc này được ghi vào nhật ký kiểm toán.
require('dotenv').config();
const bcrypt = require('bcryptjs');
const db = require('../src/db');
const sec = require('../src/admin/security');
const audit = require('../src/admin/audit');

(async () => {
    const username = String(process.argv[2] || '').toLowerCase();
    if (!username) throw new Error('Thiếu tên đăng nhập. Dùng: node scripts/reset-staff.js <tên đăng nhập>');
    const s = (await db.query('SELECT * FROM staff WHERE username = $1', [username])).rows[0];
    if (!s) throw new Error('Không có nhân viên ' + username);
    const temp = sec.tempPassword();
    await db.query(`UPDATE staff SET password_hash = $2, must_change_password = true, totp_secret = NULL, totp_enabled = false, totp_last_step = 0,
        login_failed = 0, locked_until = NULL, active = true WHERE id = $1`, [s.id, await bcrypt.hash(temp, 10)]);
    await db.query(`UPDATE staff_sessions SET ended_at = now(), end_reason = 'reset' WHERE staff_id = $1 AND ended_at IS NULL`, [s.id]);
    await audit.write({ staffName: 'Người vận hành máy chủ' }, 'RESET_STAFF_ON_SERVER', 'staff:' + s.id, `Đặt lại mật khẩu và xác thực 2 bước của ${username} bằng script trên máy chủ`);
    console.log(`Đã đặt lại tài khoản ${username}.`);
    console.log(`Mật khẩu tạm: ${temp}`);
    console.log('Lần đăng nhập tới phải đổi mật khẩu và quét lại mã xác thực 2 bước.');
    await db.pool.end();
})().catch((e) => {
    console.error(e.message);
    process.exit(1);
});
