// Tạo / cập nhật bảng (chạy nhiều lần không sao vì dùng IF NOT EXISTS) + tạo tài khoản quản trị đầu tiên
require('dotenv').config();
const fs = require('fs');
const path = require('path');
const bcrypt = require('bcryptjs');
const { pool } = require('../src/db');

(async () => {
    const sql = fs.readFileSync(path.join(__dirname, 'schema.sql'), 'utf8');
    await pool.query(sql);
    const staff = await pool.query('SELECT COUNT(*)::int AS n FROM staff');
    if (staff.rows[0].n === 0) {
        const pass = process.env.ADMIN_PASSWORD || 'Admin@2026';
        await pool.query(`INSERT INTO staff (username, full_name, role, password_hash) VALUES ('admin', 'Quản trị hệ thống', 'admin', $1)`,
            [await bcrypt.hash(pass, 10)]);
        // Đây là mật khẩu tạm: lần đăng nhập đầu bắt buộc đổi mật khẩu và bật xác thực 2 bước
        console.log('Đã tạo tài khoản web admin: admin / ' + (process.env.ADMIN_PASSWORD ? '(ADMIN_PASSWORD trong .env)' : pass));
    }
    // Khách hàng cũ chưa có thẻ: cấp thẻ ghi nợ nội địa mặc định
    const { issue } = require('../src/routes/cards');
    const noCard = await pool.query(`SELECT u.id FROM users u WHERE NOT EXISTS (SELECT 1 FROM cards c WHERE c.user_id = u.id AND c.product = 'napas')`);
    for (const u of noCard.rows) {
        const c = await pool.connect();
        try {
            await issue(c, u.id, 'napas', { physical: false });
        } finally {
            c.release();
        }
    }
    if (noCard.rows.length) console.log(`Đã cấp thẻ ghi nợ cho ${noCard.rows.length} khách hàng cũ`);
    console.log('Đã tạo / cập nhật cấu trúc CSDL');
    await pool.end();
})().catch((e) => {
    console.error(e.message);
    process.exit(1);
});
