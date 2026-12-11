/** Tra soát, khiếu nại giao dịch (phía nhân viên): nhận phiếu, trao đổi với khách, đề nghị hoàn tiền, đóng phiếu. */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const approvals = require('./approvals');
const { can } = require('./rbac');
const { intParam, maskPhone, log } = require('./util');
const { money } = require('../utils/format');
const { bad, notFound } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const CATEGORIES = {
    wrong_recipient: 'Chuyển nhầm người nhận', not_received: 'Người nhận chưa nhận được tiền', double_charge: 'Bị trừ tiền 2 lần',
    unauthorized: 'Giao dịch không do tôi thực hiện', other: 'Vấn đề khác'
};
const STATUS = { open: 'Mới tiếp nhận', processing: 'Đang xử lý', resolved: 'Đã giải quyết', rejected: 'Từ chối khiếu nại' };

/** Phiếu tra soát trả cho web. overdue = còn đang mở mà đã quá hạn xử lý. */
function caseJson(c) {
    const open = c.status === 'open' || c.status === 'processing';
    return {
        id: c.id, code: c.code, userId: c.user_id, txId: c.tx_id, category: c.category, categoryName: CATEGORIES[c.category] || c.category,
        description: c.description, status: c.status, statusName: STATUS[c.status], assigneeId: c.assignee_id, assigneeName: c.assignee_name,
        resolution: c.resolution, refundAmount: c.refund_amount, dueAt: c.due_at, overdue: open && new Date(c.due_at) < new Date(),
        createdAt: c.created_at, updatedAt: c.updated_at, resolvedAt: c.resolved_at,
        fullName: c.full_name, phone: c.phone ? maskPhone(c.phone) : undefined, txCode: c.tx_code, txAmount: c.tx_amount
    };
}

const SELECT = `SELECT c.*, u.full_name, u.phone, s.full_name AS assignee_name, t.code AS tx_code, t.amount AS tx_amount
    FROM cases c JOIN users u ON u.id = c.user_id LEFT JOIN staff s ON s.id = c.assignee_id LEFT JOIN transactions t ON t.id = c.tx_id`;

const router = express.Router();
router.use('/cases', can('cases.handle'));

// GET /admin/cases?status=&mine=1 — hàng phiếu tra soát. Mặc định chỉ hiện phiếu đang mở; phiếu gần hết hạn xếp trước
router.get('/cases', wrap(async (req, res) => {
    const where = [];
    const params = [];
    if (['open', 'processing', 'resolved', 'rejected'].includes(req.query.status)) {
        params.push(req.query.status);
        where.push(`c.status = $${params.length}`);
    } else if (req.query.status !== 'all') {
        where.push(`c.status IN ('open', 'processing')`);
    }
    if (req.query.mine === '1') {
        params.push(req.staff.id);
        where.push(`c.assignee_id = $${params.length}`);
    }
    const r = await db.query(`${SELECT} ${where.length ? 'WHERE ' + where.join(' AND ') : ''} ORDER BY (c.status IN ('open','processing')) DESC, c.due_at ASC LIMIT 300`, params);
    res.json({ items: r.rows.map(caseJson) });
}));

/**
 * Lấy phiếu theo id. lock = true thì khoá riêng dòng cases (FOR UPDATE OF c), không khoá các bảng được JOIN kèm.
 */
async function load(id, client = db, lock = false) {
    const c = (await client.query(`${SELECT} WHERE c.id = $1${lock ? ' FOR UPDATE OF c' : ''}`, [id])).rows[0];
    if (!c) throw notFound('Không tìm thấy phiếu tra soát');
    return c;
}

// GET /admin/cases/:id — chi tiết phiếu: giao dịch bị khiếu nại, toàn bộ trao đổi (gồm cả ghi chú nội bộ mà khách
// không thấy) và các đề nghị hoàn tiền
router.get('/cases/:id', wrap(async (req, res) => {
    const c = await load(intParam(req.params.id));
    const [ev, tx, ap] = await Promise.all([
        db.query('SELECT * FROM case_events WHERE case_id = $1 ORDER BY id', [c.id]),
        c.tx_id ? db.query('SELECT t.*, a.account_no FROM transactions t JOIN accounts a ON a.id = t.account_id WHERE t.id = $1', [c.tx_id]) : { rows: [] },
        db.query(`${approvals.SELECT} WHERE a.type = 'refund' AND a.ref_id = $1 ORDER BY a.id DESC`, [c.id])
    ]);
    res.json({
        ...caseJson(c),
        transaction: tx.rows[0] ? { ...ledger.toJson(tx.rows[0]), accountNo: tx.rows[0].account_no } : null,
        events: ev.rows.map((e) => ({ id: e.id, actor: e.actor, staffName: e.staff_name, internal: e.internal, body: e.body, createdAt: e.created_at })),
        refunds: ap.rows.map((a) => approvals.toJson(a, req.staff))
    });
}));

/** Phiếu đã đóng thì không thao tác tiếp được. */
function mustBeOpen(c) {
    if (c.status !== 'open' && c.status !== 'processing') throw bad('CASE_CLOSED', 'Phiếu tra soát đã đóng');
}

// Nhận xử lý phiếu
router.post('/cases/:id/assign', wrap(async (req, res) => {
    const c = await load(intParam(req.params.id));
    mustBeOpen(c);
    await db.tx(async (t) => {
        await t.query(`UPDATE cases SET assignee_id = $2, status = 'processing', updated_at = now() WHERE id = $1`, [c.id, req.staff.id]);
        await t.query(`INSERT INTO case_events (case_id, actor, staff_id, staff_name, internal, body) VALUES ($1, 'staff', $2, $3, true, $4)`,
            [c.id, req.staff.id, req.staff.full_name, `${req.staff.full_name} nhận xử lý phiếu`]);
        if (c.status === 'open') {
            await notify.add(t, c.user_id, { type: 'system', icon: 'info', title: 'Yêu cầu tra soát đang được xử lý',
                body: `Phiếu ${c.code} đã có nhân viên tiếp nhận. Chúng tôi sẽ phản hồi trong thời hạn cam kết.` });
        }
    });
    await log(req, 'ASSIGN_CASE', 'case:' + c.code);
    res.json({ ok: true });
}));

// Trả lời khách (khách thấy) hoặc ghi chú nội bộ (khách không thấy)
router.post('/cases/:id/events', wrap(async (req, res) => {
    const c = await load(intParam(req.params.id));
    mustBeOpen(c);
    const body = v.str(req.body.body).slice(0, 1000);
    if (!body) throw bad('EMPTY_MESSAGE', 'Nhập nội dung');
    const internal = req.body.internal === true;
    await db.tx(async (t) => {
        await t.query(`INSERT INTO case_events (case_id, actor, staff_id, staff_name, internal, body) VALUES ($1, 'staff', $2, $3, $4, $5)`,
            [c.id, req.staff.id, req.staff.full_name, internal, body]);
        await t.query('UPDATE cases SET updated_at = now() WHERE id = $1', [c.id]);
        if (!internal) {
            await notify.add(t, c.user_id, { type: 'system', icon: 'info', title: `Phản hồi tra soát ${c.code}`, body: body.slice(0, 280) });
        }
    });
    res.status(201).json({ ok: true });
}));

// Đề nghị hoàn tiền: không vượt số tiền giao dịch, phải được cấp trên duyệt
router.post('/cases/:id/refund', can('refund.request'), wrap(async (req, res) => {
    const c = await load(intParam(req.params.id));
    mustBeOpen(c);
    if (!c.tx_id) throw bad('NO_TRANSACTION', 'Phiếu không gắn với giao dịch nào nên không thể hoàn tiền');
    if (c.refund_amount > 0) throw bad('ALREADY_REFUNDED', 'Phiếu này đã được hoàn tiền');
    const amount = v.amount(req.body.amount);
    if (amount > c.tx_amount) throw bad('REFUND_TOO_HIGH', `Số tiền hoàn không được vượt giá trị giao dịch (${money(c.tx_amount)} VND)`);
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập căn cứ hoàn tiền (ít nhất 10 ký tự)');
    const a = await approvals.create(req, {
        type: 'refund', userId: c.user_id, refType: 'case', refId: c.id, amount, note,
        summary: `Hoàn ${money(amount)} VND cho ${c.full_name} theo phiếu tra soát ${c.code} (giao dịch ${c.tx_code})`,
        payload: { caseCode: c.code, txCode: c.tx_code }
    });
    await db.query(`INSERT INTO case_events (case_id, actor, staff_id, staff_name, internal, body) VALUES ($1, 'staff', $2, $3, true, $4)`,
        [c.id, req.staff.id, req.staff.full_name, `Đề nghị hoàn ${money(amount)} VND, chờ phê duyệt (${a.code})`]);
    res.status(201).json({ approvalCode: a.code, level: a.level });
}));

/**
 * Đóng phiếu với kết quả resolved (đã giải quyết) hoặc rejected (từ chối khiếu nại). Bắt buộc ghi kết quả xử lý, câu
 * này được gửi cho khách. Không cho đóng khi còn đề nghị hoàn tiền đang chờ duyệt, để không có phiếu đã đóng mà tiền
 * hoàn còn treo.
 */
async function close(req, res, status) {
    const resolution = v.str(req.body.resolution).slice(0, 1000);
    if (resolution.length < 10) throw bad('RESOLUTION_REQUIRED', 'Nhập kết quả xử lý gửi cho khách hàng (ít nhất 10 ký tự)');
    const c = await db.tx(async (t) => {
        const row = await load(intParam(req.params.id), t, true);
        mustBeOpen(row);
        const pending = await t.query(`SELECT 1 FROM approvals WHERE type = 'refund' AND ref_id = $1 AND status = 'pending'`, [row.id]);
        if (pending.rows.length) throw bad('REFUND_PENDING', 'Còn đề nghị hoàn tiền đang chờ duyệt, chưa thể đóng phiếu');
        await t.query(`UPDATE cases SET status = $2, resolution = $3, resolved_at = now(), updated_at = now(), assignee_id = COALESCE(assignee_id, $4) WHERE id = $1`,
            [row.id, status, resolution, req.staff.id]);
        await t.query(`INSERT INTO case_events (case_id, actor, staff_id, staff_name, body) VALUES ($1, 'staff', $2, $3, $4)`,
            [row.id, req.staff.id, req.staff.full_name, (status === 'resolved' ? 'Kết quả xử lý: ' : 'Từ chối khiếu nại: ') + resolution]);
        await notify.add(t, row.user_id, { type: 'system', icon: status === 'resolved' ? 'shield' : 'alert',
            title: status === 'resolved' ? `Đã giải quyết tra soát ${row.code}` : `Kết quả tra soát ${row.code}`, body: resolution.slice(0, 280) });
        return row;
    });
    await log(req, status === 'resolved' ? 'RESOLVE_CASE' : 'REJECT_CASE', 'case:' + c.code, resolution, { before: { status: c.status }, after: { status } });
    res.json({ ok: true });
}

// POST /admin/cases/:id/resolve và /reject — đóng phiếu
router.post('/cases/:id/resolve', wrap((req, res) => close(req, res, 'resolved')));
router.post('/cases/:id/reject', wrap((req, res) => close(req, res, 'rejected')));

module.exports = { router, CATEGORIES, STATUS, caseJson };
