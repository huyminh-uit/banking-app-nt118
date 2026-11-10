// Tạo bảng (chạy nhiều lần không sao vì dùng IF NOT EXISTS)
const fs = require('fs');
const path = require('path');
const { pool } = require('../src/db');

(async () => {
    const sql = fs.readFileSync(path.join(__dirname, 'schema.sql'), 'utf8');
    await pool.query(sql);
    console.log('Đã tạo / cập nhật cấu trúc CSDL');
    await pool.end();
})().catch((e) => {
    console.error(e.message);
    process.exit(1);
});
