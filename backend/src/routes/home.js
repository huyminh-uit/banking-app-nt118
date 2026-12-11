/**
 * API /home cho màn Trang chủ của app.
 */
const express = require('express');
const db = require('../db');
const ledger = require('../services/ledger');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** GET /home — mọi thứ màn Trang chủ cần trong 1 lần gọi. */
router.get('/', wrap(async (req, res) => {
    const u = req.user;
    const acc = (await db.query('SELECT * FROM accounts WHERE user_id = $1', [u.id])).rows[0];
    const recent = await db.query('SELECT * FROM transactions WHERE account_id = $1 ORDER BY id DESC LIMIT 5', [acc.id]);
    const unread = await db.query('SELECT COUNT(*)::int AS n FROM notifications WHERE user_id = $1 AND read_at IS NULL', [u.id]);
    res.json({
        user: { id: u.id, fullName: u.full_name, phone: u.phone, email: u.email, ekycStatus: u.ekyc_status },
        account: { accountNo: acc.account_no, balance: acc.balance, status: acc.status },
        recentTransactions: recent.rows.map(ledger.toJson),
        unreadNotifications: unread.rows[0].n
    });
}));

module.exports = { router };
