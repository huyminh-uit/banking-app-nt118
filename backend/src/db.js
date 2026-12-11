/**
 * Kết nối PostgreSQL dùng chung (pool 10 kết nối). Cả backend chỉ dùng 2 hàm: query() cho câu lệnh đơn, tx() cho
 * chuỗi lệnh phải cùng thành công hoặc cùng huỷ.
 * Quy ước: hàm nào nhận tham số tên client hoặc c thì đang chạy BÊN TRONG 1 transaction và phải dùng đúng client đó.
 * Gọi db.query ở trong tx() là đi kết nối khác, nằm ngoài transaction, sẽ không thấy dòng đang khoá và không được
 * ROLLBACK cùng.
 */
const { Pool, types } = require('pg');
const config = require('./config');

// BIGINT (int8) trả về dạng số thay vì chuỗi. Số dư tối đa vài nghìn tỷ nên vẫn nằm trong giới hạn an toàn của JS.
types.setTypeParser(20, (v) => parseInt(v, 10));
// NUMERIC -> số thực
types.setTypeParser(1700, (v) => parseFloat(v));
// DATE giữ nguyên chuỗi 'YYYY-MM-DD' để không bị lệch múi giờ
types.setTypeParser(1082, (v) => v);

const pool = new Pool({ connectionString: config.databaseUrl, max: 10 });

pool.on('error', (err) => console.error('Lỗi kết nối PostgreSQL:', err.message));

/** Chạy 1 câu lệnh. */
function query(text, params) {
    return pool.query(text, params);
}

/** Chạy nhiều câu lệnh trong 1 transaction, lỗi thì ROLLBACK hết. */
async function tx(fn) {
    const client = await pool.connect();
    try {
        await client.query('BEGIN');
        const result = await fn(client);
        await client.query('COMMIT');
        return result;
    } catch (e) {
        await client.query('ROLLBACK').catch(() => {});
        throw e;
    } finally {
        client.release();
    }
}

module.exports = { pool, query, tx };
