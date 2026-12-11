/**
 * API /recipients: danh bạ người nhận đã lưu và danh sách người nhận gần đây.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** Người nhận trả cho app. */
const json = (r) => ({ id: r.id, name: r.name, accountNo: r.account_no, bankCode: r.bank_code });

// GET /recipients — danh bạ đã lưu, xếp theo tên
router.get('/', wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM recipients WHERE user_id = $1 ORDER BY name', [req.user.id]);
    res.json(r.rows.map(json));
}));

/** Người nhận gần đây: lấy từ các giao dịch chuyển tiền đi, mới nhất trước. */
router.get('/recent', wrap(async (req, res) => {
    const r = await db.query(
        `SELECT counterparty_name AS name, counterparty_account AS account_no, counterparty_bank AS bank_code,
                MAX(t.id) AS last_id
         FROM transactions t JOIN accounts a ON a.id = t.account_id
         WHERE a.user_id = $1 AND t.direction = 'out' AND t.type = 'transfer'
         GROUP BY 1, 2, 3 ORDER BY last_id DESC LIMIT 10`, [req.user.id]);
    res.json(r.rows.map((x) => ({ name: x.name, accountNo: x.account_no, bankCode: x.bank_code })));
}));

/** Lưu người nhận. Tên lấy từ hệ thống (không tin tên app gửi lên). */
router.post('/', wrap(async (req, res) => {
    const bankCode = v.str(req.body.bankCode).toUpperCase() || 'BAPP';
    const accountNo = v.digits(req.body.accountNo);
    let name = null;
    if (bankCode === 'BAPP') {
        const r = await db.query(
            'SELECT u.full_name, u.id FROM accounts a JOIN users u ON u.id = a.user_id WHERE a.account_no = $1', [accountNo]);
        if (r.rows.length && r.rows[0].id === req.user.id) throw bad('SAME_ACCOUNT', 'Không thể lưu tài khoản của chính bạn');
        name = r.rows[0] && r.rows[0].full_name;
    } else {
        const r = await db.query('SELECT holder_name FROM external_accounts WHERE bank_code = $1 AND account_no = $2',
            [bankCode, accountNo]);
        name = r.rows[0] && r.rows[0].holder_name;
    }
    if (!name) throw notFound('Không tìm thấy tài khoản người nhận');

    const r = await db.query(
        `INSERT INTO recipients (user_id, name, account_no, bank_code) VALUES ($1, $2, $3, $4)
         ON CONFLICT (user_id, account_no, bank_code) DO UPDATE SET name = EXCLUDED.name RETURNING *`,
        [req.user.id, name, accountNo, bankCode]);
    res.status(201).json(json(r.rows[0]));
}));

// DELETE /recipients/:id — xoá khỏi danh bạ (chỉ xoá được dòng của mình)
router.delete('/:id', wrap(async (req, res) => {
    const r = await db.query('DELETE FROM recipients WHERE id = $1 AND user_id = $2', [parseInt(req.params.id, 10) || 0, req.user.id]);
    if (!r.rowCount) throw notFound('Không tìm thấy người nhận');
    res.json({ ok: true });
}));

module.exports = { router };
