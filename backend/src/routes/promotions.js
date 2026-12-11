/** Ưu đãi đang chạy hiển thị trong app. Nội dung do nhân viên lập trên web nội bộ và phải được duyệt mới lên app. */
const express = require('express');
const db = require('../db');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');
const cashback = require('../services/cashback');

const router = express.Router();
router.use(requireAuth);

const CATEGORIES = { card: 'Thẻ', loan: 'Vay', savings: 'Tiết kiệm', payment: 'Thanh toán', other: 'Khác' };

/** Chương trình ưu đãi trả cho app / web nội bộ. */
const json = (p) => ({
    id: p.id, code: p.code, title: p.title, summary: p.summary, body: p.body, category: p.category,
    categoryName: CATEGORIES[p.category] || CATEGORIES.other, startsOn: p.starts_on, endsOn: p.ends_on, status: p.status,
    // phần hoàn tiền; reward = null là chương trình chỉ để thông báo
    reward: p.apply_to ? {
        applyTo: p.apply_to, applyToName: cashback.APPLY[p.apply_to], percent: p.percent, maxPerTx: p.max_per_tx, perCustomer: p.per_customer
    } : null
});

/** Ngày hôm nay theo giờ Việt Nam (YYYY-MM-DD). */
const todayVN = () => new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);

// GET /promotions — các chương trình đang trong thời gian áp dụng, sắp hết hạn xếp trước
router.get('/', wrap(async (req, res) => {
    const r = await db.query(
        `SELECT * FROM promotions WHERE status = 'active' AND starts_on <= $1 AND ends_on >= $1 ORDER BY ends_on, id DESC LIMIT 50`, [todayVN()]);
    res.json(r.rows.map(json));
}));

module.exports = { router, json, CATEGORIES, todayVN };
