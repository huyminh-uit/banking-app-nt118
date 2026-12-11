/**
 * API /banks: danh sách ngân hàng nhận chuyển khoản (kèm mã BIN dùng trong VietQR).
 */
const express = require('express');
const db = require('../db');
const { wrap } = require('../middleware/error');

const router = express.Router();

// GET /banks — không cần đăng nhập vì màn quét QR dùng được cả khi chưa đăng nhập
router.get('/', wrap(async (req, res) => {
    const r = await db.query('SELECT code, short_name, full_name, bin FROM banks ORDER BY sort_order, short_name');
    res.json(r.rows.map((b) => ({ code: b.code, shortName: b.short_name, fullName: b.full_name, bin: b.bin })));
}));

module.exports = { router };
