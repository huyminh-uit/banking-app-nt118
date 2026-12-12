/**
 * API cho nhân viên ngân hàng (web nội bộ), gắn tại /api/v1/admin. File này là điểm vào: lắp các nhóm nghiệp vụ lại,
 * và tự chứa 2 nhóm dùng chung là trang Tổng quan và Hàng chờ phê duyệt.
 * Thứ tự router.use là 3 lớp cửa:
 * 1. staffAuth.router: các API đăng nhập, không cần phiên.
 * 2. staffAuth.requireStaff: từ đây trở xuống bắt buộc có phiên làm việc hợp lệ, req.staff là nhân viên đang gọi.
 * 3. Từng API tự khai quyền cần có bằng can('...') theo bảng phân quyền trong rbac.js.
 * Thêm nhóm API mới cho web nội bộ: tạo file trong src/admin/, export router rồi thêm 1 dòng router.use ở cuối file
 * này.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const staffAuth = require('./staffAuth');
const approvals = require('./approvals');
const { has, can } = require('./rbac');
const { page, intParam } = require('./util');
const { bad, notFound, forbidden } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

router.use(staffAuth.router);
router.use(staffAuth.requireStaff);
router.use(staffAuth.authed);

// ===================== Tổng quan (mỗi chức danh thấy phần việc của mình) =====================

// GET /admin/dashboard — số liệu trang Tổng quan. Mỗi chức danh chỉ nhận phần việc của mình: khối nào cũng bọc trong
// has(s, 'quyền'), không có quyền thì trường đó không xuất hiện trong JSON và web tự ẩn ô tương ứng. todo = việc đang
// chờ mình xử lý; phần còn lại là số liệu tổng quát.
// Hồ sơ vay / thẻ đã được lập tờ trình (đang chờ người duyệt) thì không còn tính là việc của chuyên viên thẩm định
// nữa, nên có điều kiện NOT EXISTS approvals
router.get('/dashboard', wrap(async (req, res) => {
    const s = req.staff;
    const one = async (sql, p = []) => (await db.query(sql, p)).rows[0];
    const day = `date_trunc('day', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh'`;
    const todo = {};
    if (has(s, 'ekyc.review')) todo.ekyc = (await one(`SELECT COUNT(*)::int AS n FROM ekyc_requests WHERE status = 'pending'`)).n;
    if (has(s, 'loans.appraise')) {
        todo.loans = (await one(`SELECT COUNT(*)::int AS n FROM loans l WHERE l.status = 'pending'
            AND NOT EXISTS (SELECT 1 FROM approvals a WHERE a.type = 'loan_decision' AND a.ref_id = l.id AND a.status = 'pending')`)).n;
    }
    if (has(s, 'credit.appraise')) {
        todo.credit = (await one(`SELECT COUNT(*)::int AS n FROM credit_applications c WHERE c.status = 'pending'
            AND NOT EXISTS (SELECT 1 FROM approvals a WHERE a.type = 'credit_decision' AND a.ref_id = c.id AND a.status = 'pending')`)).n;
    }
    if (has(s, 'approvals.decide')) {
        todo.approvals = (await one(`SELECT COUNT(*)::int AS n FROM approvals WHERE status = 'pending' AND maker_id <> $1
            AND (level = 'supervisor' OR $2 = 'director')`, [s.id, s.role])).n;
    }
    if (has(s, 'approvals.own')) todo.myRequests = (await one(`SELECT COUNT(*)::int AS n FROM approvals WHERE status = 'pending' AND maker_id = $1`, [s.id])).n;
    if (has(s, 'cases.handle')) {
        const c = await one(`SELECT COUNT(*)::int AS open, COUNT(*) FILTER (WHERE due_at < now())::int AS overdue FROM cases WHERE status IN ('open', 'processing')`);
        todo.cases = c.open;
        todo.casesOverdue = c.overdue;
    }
    if (has(s, 'credit.appraise')) todo.cardsOverdue = (await one(`SELECT COUNT(*)::int AS n FROM card_statements WHERE status = 'overdue'`)).n;
    if (has(s, 'alerts.view')) todo.alerts = (await one(`SELECT COUNT(*)::int AS n FROM alerts WHERE status = 'open'`)).n;
    if (has(s, 'chat.handle')) todo.chats = (await one(`SELECT COUNT(*)::int AS n FROM chat_threads WHERE status = 'open' AND unread_staff > 0`)).n;

    const out = { todo };
    if (has(s, 'customers.view')) {
        const c = await one(`SELECT COUNT(*)::int AS total, COUNT(*) FILTER (WHERE created_at >= ${day})::int AS new_today,
            COUNT(*) FILTER (WHERE status = 'locked')::int AS locked, COUNT(*) FILTER (WHERE ekyc_status = 'verified')::int AS verified FROM users`);
        out.customers = { total: c.total, newToday: c.new_today, locked: c.locked, verified: c.verified };
    }
    if (has(s, 'tx.view')) {
        const t = await one(`SELECT COUNT(*)::int AS count, COALESCE(SUM(amount), 0)::bigint AS volume FROM transactions WHERE direction = 'out' AND created_at >= ${day}`);
        out.today = { count: t.count, volume: t.volume };
        out.last7Days = (await db.query(`SELECT to_char(d, 'YYYY-MM-DD') AS day, COALESCE(SUM(t.amount), 0)::bigint AS volume, COUNT(t.id)::int AS count
            FROM generate_series((now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date - 6, (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date, '1 day') d
            LEFT JOIN transactions t ON t.direction = 'out' AND (t.created_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date = d GROUP BY d ORDER BY d`)).rows;
        out.deposits = (await one('SELECT COALESCE(SUM(balance), 0)::bigint AS n FROM accounts')).n;
    }
    if (has(s, 'loans.view')) {
        const l = await one(`SELECT COALESCE(SUM(amount - paid_principal), 0)::bigint AS outstanding, COUNT(*)::int AS active FROM loans WHERE status = 'active'`);
        out.loans = { outstanding: l.outstanding, active: l.active };
    }
    if (has(s, 'staff.manage')) {
        const st = await one(`SELECT COUNT(*) FILTER (WHERE active)::int AS active, COUNT(*) FILTER (WHERE active AND NOT totp_enabled)::int AS no2fa,
            COUNT(*) FILTER (WHERE locked_until > now())::int AS locked FROM staff`);
        const fl = await one(`SELECT COUNT(*)::int AS n FROM staff_logins WHERE result <> 'ok' AND created_at > now() - interval '24 hours'`);
        out.system = { staffActive: st.active, staffNo2fa: st.no2fa, staffLocked: st.locked, failedLogins24h: fl.n };
    }
    res.json(out);
}));

// ===================== Hàng chờ phê duyệt =====================

// GET /admin/approvals?status=&type=&mine=1 — hàng chờ phê duyệt. Yêu cầu đang chờ xếp cũ trước (ai tới trước xử lý
// trước), đã xử lý thì mới nhất trước
router.get('/approvals', can('approvals.decide', 'approvals.own'), wrap(async (req, res) => {
    const { limit, offset } = page(req, 30);
    const where = [];
    const params = [];
    const status = ['pending', 'approved', 'rejected', 'cancelled'].includes(req.query.status) ? req.query.status : 'pending';
    params.push(status);
    where.push(`a.status = $${params.length}`);
    // Người lập chỉ thấy yêu cầu của mình; người duyệt thấy toàn bộ
    if (!has(req.staff, 'approvals.decide') || req.query.mine === '1') {
        params.push(req.staff.id);
        where.push(`a.maker_id = $${params.length}`);
    }
    if (req.query.type) {
        params.push(v.str(req.query.type));
        where.push(`a.type = $${params.length}`);
    }
    const w = 'WHERE ' + where.join(' AND ');
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM approvals a ${w}`, params)).rows[0].n;
    const r = await db.query(`${approvals.SELECT} ${w} ORDER BY a.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map((a) => approvals.toJson(a, req.staff)), total, types: approvals.TYPES });
}));

/** Lấy 1 yêu cầu theo id. Người không có quyền duyệt chỉ xem được yêu cầu do chính mình lập. */
async function loadApproval(req) {
    const a = (await db.query(`${approvals.SELECT} WHERE a.id = $1`, [intParam(req.params.id)])).rows[0];
    if (!a) throw notFound('Không tìm thấy yêu cầu');
    if (!has(req.staff, 'approvals.decide') && String(a.maker_id) !== String(req.staff.id)) throw forbidden('NO_PERMISSION', 'Bạn không được xem yêu cầu này');
    return a;
}

// GET /admin/approvals/:id — chi tiết 1 yêu cầu
router.get('/approvals/:id', can('approvals.decide', 'approvals.own'), wrap(async (req, res) => {
    res.json(approvals.toJson(await loadApproval(req), req.staff));
}));

// POST /admin/approvals/:id/approve và /reject — người duyệt quyết định. Toàn bộ kiểm tra (không tự duyệt, đúng cấp)
// và việc thực hiện nằm trong approvals.decide()
router.post('/approvals/:id/approve', can('approvals.decide'), wrap(async (req, res) => {
    const out = await approvals.decide(req, intParam(req.params.id), true, req.body.note);
    res.json({ ok: true, result: out.result });
}));

router.post('/approvals/:id/reject', can('approvals.decide'), wrap(async (req, res) => {
    await approvals.decide(req, intParam(req.params.id), false, req.body.note);
    res.json({ ok: true });
}));

// Người lập rút lại yêu cầu của mình khi chưa ai duyệt
router.post('/approvals/:id/cancel', can('approvals.own', 'approvals.decide'), wrap(async (req, res) => {
    const r = await db.query(`UPDATE approvals SET status = 'cancelled', decided_at = now() WHERE id = $1 AND maker_id = $2 AND status = 'pending' RETURNING code`,
        [intParam(req.params.id), req.staff.id]);
    if (!r.rows.length) throw bad('CANNOT_CANCEL', 'Chỉ rút được yêu cầu do mình lập và đang chờ duyệt');
    await require('./util').log(req, 'CANCEL_REQUEST', 'approval:' + r.rows[0].code);
    res.json({ ok: true });
}));

router.use(require('./customers').router);
router.use(require('./ekyc').router);
router.use(require('./credit').router);
router.use(require('./ops').router);
router.use(require('./promotions').router);
router.use(require('./loanProducts').router);
router.use(require('./cases').router);
router.use(require('./alerts').router);
router.use(require('./reports').router);
router.use(require('./system').router);

module.exports = router;
