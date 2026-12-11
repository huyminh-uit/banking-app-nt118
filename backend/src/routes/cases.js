/** Tra soát giao dịch (phía khách hàng): gửi yêu cầu cho 1 giao dịch, theo dõi trạng thái, trao đổi thêm với ngân hàng. */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const v = require('../utils/validate');
const notify = require('../services/notify');
const params = require('../admin/params');
const { CATEGORIES, STATUS } = require('../admin/cases');
const { bad, notFound, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const MAX_AGE_DAYS = 60;   // chỉ nhận tra soát trong 60 ngày kể từ ngày giao dịch

/** Phiếu tra soát trả cho app. open = còn đang xử lý (trạng thái open hoặc processing). */
function json(c) {
    const open = c.status === 'open' || c.status === 'processing';
    return {
        code: c.code, category: c.category, categoryName: CATEGORIES[c.category], description: c.description, status: c.status,
        statusName: STATUS[c.status], resolution: c.resolution, refundAmount: c.refund_amount, dueAt: c.due_at, open,
        createdAt: c.created_at, resolvedAt: c.resolved_at, txId: c.tx_id, txCode: c.tx_code, txAmount: c.tx_amount
    };
}

const SELECT = `SELECT c.*, t.code AS tx_code, t.amount AS tx_amount FROM cases c LEFT JOIN transactions t ON t.id = c.tx_id`;

// GET /cases — các yêu cầu tra soát của tôi
router.get('/', wrap(async (req, res) => {
    const r = await db.query(`${SELECT} WHERE c.user_id = $1 ORDER BY c.id DESC LIMIT 50`, [req.user.id]);
    res.json({ items: r.rows.map(json), categories: Object.entries(CATEGORIES).map(([key, name]) => ({ key, name })) });
}));

// POST /cases { txId, category, description } — gửi yêu cầu tra soát cho 1 giao dịch CỦA MÌNH, trong vòng 60 ngày, và
// giao dịch đó chưa có phiếu nào đang mở. Hạn xử lý (due_at) = bây giờ + số giờ SLA lấy từ tham số case.sla_hours
// (đổi được trên web nội bộ). Mô tả ban đầu được ghi luôn thành dòng trao đổi đầu tiên của phiếu
router.post('/', wrap(async (req, res) => {
    const category = v.str(req.body.category);
    if (!CATEGORIES[category]) throw bad('INVALID_CATEGORY', 'Chọn loại vấn đề cần tra soát');
    const description = v.str(req.body.description).slice(0, 1000);
    if (description.length < 10) throw bad('DESCRIPTION_REQUIRED', 'Mô tả vấn đề ít nhất 10 ký tự để ngân hàng xử lý nhanh hơn');
    const tx = (await db.query(`SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.account_id WHERE t.id = $1 AND a.user_id = $2`,
        [parseInt(req.body.txId, 10) || 0, req.user.id])).rows[0];
    if (!tx) throw notFound('Không tìm thấy giao dịch');
    if (Date.now() - new Date(tx.created_at).getTime() > MAX_AGE_DAYS * 86400000) {
        throw bad('TOO_OLD', `Chỉ nhận tra soát trong ${MAX_AGE_DAYS} ngày kể từ ngày giao dịch`);
    }
    const dup = await db.query(`SELECT code FROM cases WHERE tx_id = $1 AND status IN ('open', 'processing')`, [tx.id]);
    if (dup.rows.length) throw conflict('CASE_EXISTS', `Giao dịch này đang được tra soát (phiếu ${dup.rows[0].code})`);
    const vn = new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(2, 10).replace(/-/g, '');
    const code = `TS${vn}-${crypto.randomInt(1000, 9999)}`;
    const hours = await params.get('case.sla_hours');
    const c = await db.tx(async (t) => {
        const r = await t.query(`INSERT INTO cases (code, user_id, tx_id, category, description, due_at)
            VALUES ($1,$2,$3,$4,$5, now() + ($6 || ' hours')::interval) RETURNING *`, [code, req.user.id, tx.id, category, description, String(hours)]);
        await t.query(`INSERT INTO case_events (case_id, actor, body) VALUES ($1, 'customer', $2)`, [r.rows[0].id, description]);
        await notify.add(t, req.user.id, { type: 'system', icon: 'info', title: 'Đã tiếp nhận yêu cầu tra soát',
            body: `Phiếu ${code} cho giao dịch ${tx.code}. Thời hạn xử lý ${Math.round(hours / 24)} ngày.` });
        return r.rows[0];
    });
    res.status(201).json(json({ ...c, tx_code: tx.code, tx_amount: tx.amount }));
}));

/** Lấy phiếu theo mã, chỉ khi là phiếu của người đang đăng nhập. */
async function mine(userId, code) {
    const c = (await db.query(`${SELECT} WHERE c.code = $1 AND c.user_id = $2`, [v.str(code), userId])).rows[0];
    if (!c) throw notFound('Không tìm thấy yêu cầu tra soát');
    return c;
}

// GET /cases/:code — chi tiết + trao đổi (không gồm ghi chú nội bộ của ngân hàng)
router.get('/:code', wrap(async (req, res) => {
    const c = await mine(req.user.id, req.params.code);
    const ev = await db.query('SELECT * FROM case_events WHERE case_id = $1 AND internal = false ORDER BY id', [c.id]);
    res.json({ ...json(c), events: ev.rows.map((e) => ({ id: e.id, actor: e.actor, body: e.body, createdAt: e.created_at })) });
}));

// POST /cases/:code/reply { body } — bổ sung thông tin
router.post('/:code/reply', wrap(async (req, res) => {
    const c = await mine(req.user.id, req.params.code);
    if (c.status !== 'open' && c.status !== 'processing') throw bad('CASE_CLOSED', 'Yêu cầu tra soát đã đóng');
    const body = v.str(req.body.body).slice(0, 1000);
    if (!body) throw bad('EMPTY_MESSAGE', 'Nhập nội dung');
    await db.query(`INSERT INTO case_events (case_id, actor, body) VALUES ($1, 'customer', $2)`, [c.id, body]);
    await db.query('UPDATE cases SET updated_at = now() WHERE id = $1', [c.id]);
    res.status(201).json({ ok: true });
}));

module.exports = { router };
