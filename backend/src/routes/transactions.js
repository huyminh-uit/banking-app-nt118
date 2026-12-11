/**
 * API /transactions: lịch sử giao dịch (có lọc + phân trang), tổng hợp theo tháng cho màn Thống kê, chi tiết và sửa
 * danh mục 1 giao dịch.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const ledger = require('../services/ledger');
const categories = require('../utils/categories');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/**
 * '2026-11-20' → mốc thời gian đầu ngày hoặc cuối ngày đó theo giờ Việt Nam. Sai định dạng trả null (coi như không
 * lọc).
 */
function parseDate(s, endOfDay) {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(v.str(s));
    if (!m) return null;
    // Ngày theo giờ Việt Nam
    return new Date(`${m[1]}-${m[2]}-${m[3]}T${endOfDay ? '23:59:59.999' : '00:00:00'}+07:00`);
}

/**
 * GET /transactions
 * Lọc: from, to (YYYY-MM-DD), direction (in|out), category, q (tìm tên / nội dung / mã), before (id, để tải trang
 * tiếp), limit (mặc định 30, tối đa 200).
 * Câu WHERE được ghép dần nhưng mọi giá trị người dùng gửi đều đi qua tham số $1, $2... (hàm add), không nối thẳng
 * vào chuỗi SQL → không dính SQL injection.
 * Phân trang theo id chứ không theo số trang: app gửi before = id cuối của trang trước. Cách này không bị lặp / sót
 * dòng khi có giao dịch mới chen vào giữa 2 lần tải. Lấy dư 1 dòng (limit + 1) để biết còn trang sau không mà khỏi
 * phải COUNT.
 */
router.get('/', wrap(async (req, res) => {
    const acc = (await db.query('SELECT id FROM accounts WHERE user_id = $1', [req.user.id])).rows[0];
    const where = ['account_id = $1'];
    const params = [acc.id];
    const add = (sql, val) => {
        params.push(val);
        where.push(sql.replace('?', `$${params.length}`));
    };

    const from = parseDate(req.query.from, false);
    const to = parseDate(req.query.to, true);
    if (from) add('created_at >= ?', from);
    if (to) add('created_at <= ?', to);
    if (req.query.direction === 'in' || req.query.direction === 'out') add('direction = ?', req.query.direction);
    if (req.query.category) add('category = ?', v.str(req.query.category));
    if (req.query.q) {
        params.push(`%${v.str(req.query.q)}%`);
        const i = params.length;
        where.push(`(counterparty_name ILIKE $${i} OR note ILIKE $${i} OR code ILIKE $${i})`);
    }
    if (req.query.before) add('id < ?', parseInt(req.query.before, 10) || 0);

    const limit = Math.min(Math.max(parseInt(req.query.limit, 10) || 30, 1), 200);
    const sql = `SELECT * FROM transactions WHERE ${where.join(' AND ')} ORDER BY id DESC LIMIT ${limit + 1}`;
    const r = await db.query(sql, params);
    const items = r.rows.slice(0, limit).map(ledger.toJson);
    res.json({ items, hasMore: r.rows.length > limit, nextBefore: items.length ? items[items.length - 1].id : null });
}));

/** Tổng tiền vào / ra theo tháng và theo danh mục (màn Thống kê). month=YYYY-MM */
router.get('/summary', wrap(async (req, res) => {
    const m = /^(\d{4})-(\d{2})$/.exec(v.str(req.query.month));
    const now = new Date(Date.now() + 7 * 3600 * 1000);
    const year = m ? parseInt(m[1], 10) : now.getUTCFullYear();
    const month = m ? parseInt(m[2], 10) : now.getUTCMonth() + 1;
    const start = new Date(`${year}-${String(month).padStart(2, '0')}-01T00:00:00+07:00`);
    const end = new Date(start);
    end.setUTCMonth(end.getUTCMonth() + 1);

    const acc = (await db.query('SELECT id FROM accounts WHERE user_id = $1', [req.user.id])).rows[0];
    const totals = await db.query(
        `SELECT direction, COALESCE(SUM(amount), 0) AS total, COUNT(*) AS count FROM transactions
         WHERE account_id = $1 AND created_at >= $2 AND created_at < $3 GROUP BY direction`, [acc.id, start, end]);
    const byCat = await db.query(
        `SELECT category, SUM(amount) AS total, COUNT(*) AS count FROM transactions
         WHERE account_id = $1 AND direction = 'out' AND created_at >= $2 AND created_at < $3
         GROUP BY category ORDER BY total DESC`, [acc.id, start, end]);

    const get = (d) => totals.rows.find((x) => x.direction === d) || { total: 0, count: 0 };
    res.json({
        month: `${year}-${String(month).padStart(2, '0')}`,
        totalIn: get('in').total,
        totalOut: get('out').total,
        countIn: parseInt(get('in').count, 10),
        countOut: parseInt(get('out').count, 10),
        categories: byCat.rows.map((x) => ({ category: x.category, total: x.total, count: parseInt(x.count, 10) }))
    });
}));

/**
 * Lấy giao dịch theo id nhưng chỉ khi nó thuộc tài khoản của người đang đăng nhập. Của người khác cũng trả 404 như
 * không tồn tại.
 */
async function findMine(req) {
    const r = await db.query(
        `SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.account_id
         WHERE t.id = $1 AND a.user_id = $2`, [parseInt(req.params.id, 10) || 0, req.user.id]);
    if (!r.rows.length) throw notFound('Không tìm thấy giao dịch');
    return r.rows[0];
}

// GET /transactions/:id — chi tiết 1 giao dịch (app mở từ thông báo biến động số dư)
router.get('/:id', wrap(async (req, res) => {
    res.json(ledger.toJson(await findMine(req)));
}));

/** Sửa danh mục giao dịch. */
router.patch('/:id', wrap(async (req, res) => {
    const t = await findMine(req);
    const category = v.str(req.body.category);
    if (!categories.ALL.includes(category)) throw bad('INVALID_CATEGORY', 'Danh mục không hợp lệ');
    const r = await db.query('UPDATE transactions SET category = $1, category_by_user = true WHERE id = $2 RETURNING *',
        [category, t.id]);
    res.json(ledger.toJson(r.rows[0]));
}));

module.exports = { router };
