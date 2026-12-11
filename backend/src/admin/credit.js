/** Tín dụng và thẻ: chuyên viên thẩm định lập tờ trình, cấp có thẩm quyền phê duyệt ở hàng chờ. */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const notify = require('../services/notify');
const cards = require('../routes/cards');
const loans = require('../routes/loans');
const documents = require('../routes/documents');
const creditCard = require('../services/credit');
const uploads = require('../services/uploads');
const approvals = require('./approvals');
const { can, has } = require('./rbac');
const { page, intParam, maskPhone, log } = require('./util');
const { money } = require('../utils/format');
const { bad, notFound, forbidden } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

// ===================== Khoản vay =====================

// GET /admin/loans?status= — danh sách hồ sơ / khoản vay theo trạng thái, kèm hạng chấm điểm và mã tờ trình đang chờ
// duyệt (nếu chuyên viên đã lập)
router.get('/loans', can('loans.view'), wrap(async (req, res) => {
    const status = ['pending', 'active', 'closed', 'rejected', 'cancelled'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`SELECT l.*, u.full_name, u.phone, a.account_no,
        (SELECT code FROM approvals p WHERE p.type = 'loan_decision' AND p.ref_id = l.id AND p.status = 'pending') AS approval_code
        FROM loans l JOIN users u ON u.id = l.user_id JOIN accounts a ON a.user_id = u.id
        WHERE l.status = $1 ORDER BY l.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 300`, [status]);
    res.json({ items: r.rows.map((l) => ({
        ...loans.loanJson(l), id: l.id, userId: l.user_id, fullName: l.full_name, phone: maskPhone(l.phone), accountNo: l.account_no,
        grade: l.score ? l.score.grade : null, scoreTotal: l.score ? l.score.total : null, approvalCode: l.approval_code
    })) });
}));

// GET /admin/loans/:id — toàn cảnh 1 hồ sơ vay cho người thẩm định: thông tin khách, lịch trả nợ, tỷ lệ trả nợ / thu
// nhập, các khoản vay khác, bảng chấm điểm, giấy tờ đã nộp, cấp phải duyệt (theo số tiền) và lịch sử các tờ trình
// trước
router.get('/loans/:id', can('loans.view'), wrap(async (req, res) => {
    const l = (await db.query(`SELECT l.*, u.full_name, u.phone, u.ekyc_status, u.created_at AS customer_since, u.id_number, a.account_no, a.balance
        FROM loans l JOIN users u ON u.id = l.user_id JOIN accounts a ON a.user_id = u.id WHERE l.id = $1`, [intParam(req.params.id)])).rows[0];
    if (!l) throw notFound('Không tìm thấy hồ sơ vay');
    const other = await db.query(`SELECT COUNT(*) FILTER (WHERE status = 'active')::int AS active,
        COALESCE(SUM(amount - paid_principal) FILTER (WHERE status = 'active'), 0)::bigint AS outstanding FROM loans WHERE user_id = $1 AND id <> $2`, [l.user_id, l.id]);
    const s = loans.summary(l);
    const monthly = s.rows.length ? s.rows[0].total : 0;
    // Hồ sơ nộp trước khi có thẻ điểm: chấm theo dữ liệu hiện tại
    const score = l.score || await loans.scoreFor({ id: l.user_id, created_at: l.customer_since, id_number: l.id_number }, l);
    const history = await db.query(`${approvals.SELECT} WHERE a.type = 'loan_decision' AND a.ref_id = $1 ORDER BY a.id DESC`, [l.id]);
    res.json({
        ...loans.loanJson(l, true), id: l.id, userId: l.user_id, fullName: l.full_name, phone: maskPhone(l.phone), accountNo: l.account_no, balance: l.balance,
        ekycStatus: l.ekyc_status, customerSince: l.customer_since, income: l.income, job: l.income_source, business: l.business,
        firstPayment: monthly, debtToIncome: l.income ? Number((monthly / l.income).toFixed(3)) : null, lateFeePaid: l.late_fee_paid,
        otherLoans: other.rows[0], score, requiredLevel: await approvals.levelFor(l.amount),
        approvals: history.rows.map((a) => approvals.toJson(a, req.staff)),
        documents: await documents.listFor({ loanId: l.id })
    });
}));

// Tờ trình thẩm định: đề xuất cho vay hoặc từ chối → chuyển cấp phê duyệt
router.post('/loans/:id/appraise', can('loans.appraise'), wrap(async (req, res) => {
    const l = (await db.query('SELECT l.*, u.full_name FROM loans l JOIN users u ON u.id = l.user_id WHERE l.id = $1', [intParam(req.params.id)])).rows[0];
    if (!l) throw notFound('Không tìm thấy hồ sơ vay');
    if (l.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ không ở trạng thái chờ thẩm định');
    const decision = req.body.decision === 'approve' ? 'approve' : req.body.decision === 'reject' ? 'reject' : null;
    if (!decision) throw bad('INVALID_DECISION', 'Chọn đề xuất cho vay hoặc từ chối');
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập nhận xét thẩm định (ít nhất 10 ký tự)');
    const reason = v.str(req.body.reason).slice(0, 300);
    if (decision === 'reject' && !reason) throw bad('REASON_REQUIRED', 'Nhập lý do từ chối sẽ gửi cho khách hàng');
    const a = await approvals.create(req, {
        type: 'loan_decision', userId: l.user_id, refType: 'loan', refId: l.id, amount: l.amount, note,
        summary: `${decision === 'approve' ? 'Đề xuất CHO VAY' : 'Đề xuất TỪ CHỐI'} hồ sơ ${l.code} – ${l.full_name}: ${money(l.amount)} VND, ${l.months} tháng, ${Number(l.rate)}%/năm`,
        payload: { decision, reason: reason || null, loanCode: l.code, grade: l.score ? l.score.grade : null }
    });
    res.status(201).json({ approvalCode: a.code, level: a.level });
}));

// ===================== Thẻ tín dụng =====================

// GET /admin/credit-applications?status= — hồ sơ thẻ tín dụng kèm giấy tờ. Giấy tờ của tất cả hồ sơ lấy bằng 1 câu
// truy vấn rồi chia về từng hồ sơ, không truy vấn lặp theo từng dòng
router.get('/credit-applications', can('credit.appraise', 'cards.view'), wrap(async (req, res) => {
    const status = ['pending', 'approved', 'rejected'].includes(req.query.status) ? req.query.status : 'pending';
    const r = await db.query(`SELECT c.*, u.full_name, u.phone, u.ekyc_status,
        (SELECT code FROM approvals p WHERE p.type = 'credit_decision' AND p.ref_id = c.id AND p.status = 'pending') AS approval_code
        FROM credit_applications c JOIN users u ON u.id = c.user_id
        WHERE c.status = $1 ORDER BY c.id ${status === 'pending' ? 'ASC' : 'DESC'} LIMIT 300`, [status]);
    const docs = await db.query('SELECT * FROM documents WHERE credit_app_id = ANY($1) ORDER BY id', [r.rows.map((a) => a.id)]);
    res.json({ items: r.rows.map((a) => ({ ...cards.appJson(a), id: a.id, userId: a.user_id, fullName: a.full_name, phone: maskPhone(a.phone),
        ekycStatus: a.ekyc_status, incomeSource: a.income_source, job: a.job, approvalCode: a.approval_code,
        documents: docs.rows.filter((d) => d.credit_app_id === a.id).map(documents.json) })) });
}));

// POST /admin/credit-applications/:id/appraise — chuyên viên thẻ thẩm định xong thì LẬP TỜ TRÌNH (đề xuất cấp với hạn
// mức nào, hoặc từ chối vì sao). Route này không tự cấp thẻ: nó chỉ tạo 1 yêu cầu trong hàng chờ, thẻ được phát hành
// khi người duyệt chấp thuận (EXEC.credit_decision trong approvals.js). Hạn mức đề xuất không quá 5 lần thu nhập
// tháng
router.post('/credit-applications/:id/appraise', can('credit.appraise'), wrap(async (req, res) => {
    const app = (await db.query('SELECT c.*, u.full_name FROM credit_applications c JOIN users u ON u.id = c.user_id WHERE c.id = $1', [intParam(req.params.id)])).rows[0];
    if (!app) throw notFound('Không tìm thấy hồ sơ');
    if (app.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ đã được xử lý');
    const decision = req.body.decision === 'approve' ? 'approve' : req.body.decision === 'reject' ? 'reject' : null;
    if (!decision) throw bad('INVALID_DECISION', 'Chọn đề xuất cấp thẻ hoặc từ chối');
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập nhận xét thẩm định (ít nhất 10 ký tự)');
    let limit = 0;
    const reason = v.str(req.body.reason).slice(0, 300);
    if (decision === 'approve') {
        limit = req.body.limit ? v.amount(req.body.limit) : app.requested_limit;
        if (limit < 10000000 || limit > 100000000) throw bad('INVALID_LIMIT', 'Hạn mức từ 10 đến 100 triệu');
        // Hạn mức tín chấp không vượt 5 lần thu nhập tháng khai báo
        if (app.income && limit > app.income * 5) throw bad('LIMIT_TOO_HIGH', `Hạn mức đề xuất vượt 5 lần thu nhập tháng (${money(app.income * 5)} VND)`);
    } else if (!reason) {
        throw bad('REASON_REQUIRED', 'Nhập lý do từ chối sẽ gửi cho khách hàng');
    }
    const a = await approvals.create(req, {
        type: 'credit_decision', userId: app.user_id, refType: 'credit_app', refId: app.id, amount: limit, note,
        summary: decision === 'approve' ? `Đề xuất CẤP thẻ tín dụng hạn mức ${money(limit)} VND – ${app.full_name} (hồ sơ ${app.code})`
            : `Đề xuất TỪ CHỐI hồ sơ thẻ ${app.code} – ${app.full_name}`,
        payload: { decision, limit, reason: reason || null, appCode: app.code }
    });
    res.status(201).json({ approvalCode: a.code, level: a.level });
}));

// ===================== Thẻ đang lưu hành =====================

// GET /admin/cards?kind=credit|overdue&q= — tra cứu thẻ. Số thẻ đầy đủ bị bỏ khỏi kết quả (number: undefined), nhân
// viên chỉ thấy dạng đã che
router.get('/cards', can('cards.view'), wrap(async (req, res) => {
    const { limit, offset } = page(req);
    const params = [];
    let where = `WHERE c.status <> 'closed'`;
    if (req.query.kind === 'credit') where += ` AND c.product = 'platinum'`;
    if (req.query.kind === 'overdue') where += ` AND EXISTS (SELECT 1 FROM card_statements s WHERE s.card_id = c.id AND s.status = 'overdue')`;
    const qs = v.str(req.query.q);
    if (qs) {
        params.push(`%${qs}%`);
        where += ` AND (u.full_name ILIKE $1 OR u.phone LIKE $1 OR c.number LIKE $1)`;
    }
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM cards c JOIN users u ON u.id = c.user_id ${where}`, params)).rows[0].n;
    const r = await db.query(`SELECT c.*, u.full_name, u.phone,
        (SELECT status FROM card_statements s WHERE s.card_id = c.id ORDER BY period_to DESC LIMIT 1) AS statement_status
        FROM cards c JOIN users u ON u.id = c.user_id ${where}
        ORDER BY c.id DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map((c) => ({ ...cards.cardJson(c), number: undefined, userId: c.user_id, fullName: c.full_name, phone: maskPhone(c.phone),
        statementStatus: c.statement_status })), total });
}));

// POST /admin/cards/:id/lock — ngân hàng khoá thẻ (locked_by = 'bank'), bắt buộc có lý do. Thẻ khoá kiểu này khách
// không tự mở trong app được
router.post('/cards/:id/lock', can('cards.lock'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập lý do khoá thẻ');
    const c = (await db.query(`UPDATE cards SET status = 'locked', locked_by = 'bank', updated_at = now()
        WHERE id = $1 AND status IN ('active', 'locked') RETURNING *`, [intParam(req.params.id)])).rows[0];
    if (!c) throw bad('CANNOT_LOCK', 'Không khoá được thẻ này');
    await notify.add(db, c.user_id, { type: 'system', icon: 'alert', title: 'Thẻ bị tạm khoá',
        body: `Thẻ ${cards.masked(c.number)} đã bị ngân hàng tạm khoá. Vui lòng gọi 1900 1234 để được hỗ trợ.` });
    await log(req, 'LOCK_CARD', 'card:' + c.id, reason, { after: { status: 'locked', lockedBy: 'bank' } });
    res.json({ ok: true });
}));

// POST /admin/cards/:id/unlock — mở khoá thẻ, phải ghi căn cứ. Quyền mở khoá chỉ chuyên viên thẻ và kiểm soát viên
// có, hẹp hơn quyền khoá
router.post('/cards/:id/unlock', can('cards.unlock'), wrap(async (req, res) => {
    const reason = v.str(req.body.reason).slice(0, 200);
    if (!reason) throw bad('REASON_REQUIRED', 'Nhập căn cứ mở khoá thẻ');
    const c = (await db.query(`UPDATE cards SET status = 'active', locked_by = NULL, updated_at = now()
        WHERE id = $1 AND status = 'locked' RETURNING *`, [intParam(req.params.id)])).rows[0];
    if (!c) throw bad('CANNOT_UNLOCK', 'Thẻ không ở trạng thái khoá');
    await notify.add(db, c.user_id, { type: 'system', icon: 'shield', title: 'Thẻ đã được mở khoá', body: `Thẻ ${cards.masked(c.number)} đã hoạt động trở lại.` });
    await log(req, 'UNLOCK_CARD', 'card:' + c.id, reason, { after: { status: 'active' } });
    res.json({ ok: true });
}));

// Dư nợ, sao kê, giao dịch của 1 thẻ tín dụng
router.get('/cards/:id/credit', can('cards.view'), wrap(async (req, res) => {
    const c = (await db.query(`SELECT c.*, u.full_name FROM cards c JOIN users u ON u.id = c.user_id WHERE c.id = $1`, [intParam(req.params.id)])).rows[0];
    if (!c || !creditCard.isCredit(c)) throw notFound('Không tìm thấy thẻ tín dụng');
    res.json({ ...(await creditCard.summary(c)), fullName: c.full_name, userId: c.user_id, status: c.status, numberMasked: cards.masked(c.number) });
}));

// ===================== Giấy tờ khách nộp kèm hồ sơ =====================

// Mở xem 1 giấy tờ. Chỉ người làm tín dụng / thẻ / cấp duyệt xem được, mỗi lần xem đều ghi nhật ký.
router.get('/documents/:id', wrap(async (req, res) => {
    const d = (await db.query('SELECT * FROM documents WHERE id = $1', [intParam(req.params.id)])).rows[0];
    if (!d || (!d.loan_id && !d.credit_app_id)) throw notFound('Không tìm thấy giấy tờ');
    const ok = has(req.staff, 'approvals.decide') || (d.loan_id ? has(req.staff, 'loans.view') : has(req.staff, 'credit.appraise'));
    if (!ok) throw forbidden('NO_PERMISSION', 'Chức danh của bạn không được xem giấy tờ của hồ sơ này');
    await log(req, 'VIEW_DOCUMENT', 'user:' + d.user_id, `${documents.KINDS[d.kind] || d.kind} · ${d.original_name}`);
    res.set('Cache-Control', 'private, no-store');
    res.type(d.mime);
    res.sendFile(uploads.resolve(d.file_path));
}));

module.exports = { router };
