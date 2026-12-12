/**
 * Danh mục sản phẩm vay trên web nội bộ. Ai có quyền xem khoản vay thì xem được danh mục; Kiểm soát viên lập đề xuất
 * thêm sản phẩm, sửa điều kiện (lãi suất, kỳ hạn, hạn mức), ngừng hoặc mở lại; Giám đốc chi nhánh duyệt thì thay đổi
 * mới có hiệu lực và app của khách mới thấy.
 * Không sửa trực tiếp được: mọi thay đổi đi qua hàng chờ phê duyệt và được ghi nhật ký.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const calc = require('../services/loanCalc');
const loanProducts = require('../services/loanProducts');
const approvals = require('./approvals');
const rbac = require('./rbac');
const { can } = rbac;
const { money } = require('../utils/format');
const { bad, notFound, conflict } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

const KINDS = { consumer: 'Vay cá nhân (khai thu nhập)', business: 'Vay hộ kinh doanh (khai doanh thu, được dùng tài sản đảm bảo)' };

// GET /admin/loan-products — cả sản phẩm đang chạy lẫn đã ngừng, kèm số hồ sơ / khoản vay đang dùng từng sản phẩm và
// đề xuất đang chờ duyệt (nếu có)
router.get('/loan-products', can('loans.view'), wrap(async (req, res) => {
    const r = await db.query(`SELECT p.*, m.full_name AS maker_name, k.full_name AS checker_name,
        (SELECT COUNT(*)::int FROM loans l WHERE l.product = p.key AND l.status = 'active') AS active_loans,
        (SELECT COUNT(*)::int FROM loans l WHERE l.product = p.key AND l.status = 'pending') AS pending_loans
        FROM loan_products p LEFT JOIN staff m ON m.id = p.created_by LEFT JOIN staff k ON k.id = p.approved_by
        ORDER BY (p.key = 'consumer') DESC, (p.key = 'business') DESC, p.key`);
    const pending = await db.query(`${approvals.SELECT} WHERE a.type = 'loan_product' AND a.status = 'pending' ORDER BY a.id DESC`);
    res.json({
        items: r.rows.map((p) => ({
            key: p.key, kind: p.kind, kindName: KINDS[p.kind], name: p.name, rate: Number(p.rate), terms: p.terms, min: p.min_amount, max: p.max_amount,
            status: p.status, updatedAt: p.updated_at, makerName: p.maker_name, checkerName: p.checker_name,
            activeLoans: p.active_loans, pendingLoans: p.pending_loans
        })),
        pending: pending.rows.map((a) => approvals.toJson(a, req.staff)),
        canPropose: rbac.has(req.staff, 'loanproducts.propose')
    });
}));

/** Kiểm tra và chuẩn hoá điều kiện sản phẩm khai trên form (dùng cho cả thêm mới lẫn sửa). */
function termsOf(b) {
    const name = v.str(b.name).slice(0, 60);
    if (name.length < 5) throw bad('INVALID_PRODUCT', 'Tên sản phẩm ít nhất 5 ký tự');
    const rate = Math.round(Number(b.rate) * 10) / 10;
    if (!(rate >= 3 && rate <= 30)) throw bad('INVALID_PRODUCT', 'Lãi suất từ 3% đến 30%/năm');
    const terms = [...new Set((Array.isArray(b.terms) ? b.terms : String(b.terms || '').split(',')).map((x) => parseInt(x, 10)))]
        .filter((x) => Number.isInteger(x)).sort((x, y) => x - y);
    if (!terms.length || terms.length > 6 || terms[0] < 3 || terms[terms.length - 1] > 120) {
        throw bad('INVALID_PRODUCT', 'Khai từ 1 đến 6 kỳ hạn, mỗi kỳ hạn từ 3 đến 120 tháng');
    }
    const min = Math.round(Number(b.min)), max = Math.round(Number(b.max));
    if (!(min >= 1000000)) throw bad('INVALID_PRODUCT', 'Số tiền vay tối thiểu từ 1.000.000 VND');
    if (!(max >= min && max <= 5000000000)) throw bad('INVALID_PRODUCT', 'Số tiền vay tối đa phải lớn hơn tối thiểu và không quá 5 tỷ');
    return { name, rate, terms, min, max };
}

// POST /admin/loan-products — lập đề xuất. body: action (create | update | stop | resume), key (trừ create), kind (chỉ
// create), name, rate, terms, min, max, note. Mỗi sản phẩm chỉ có 1 đề xuất chờ duyệt tại 1 thời điểm
router.post('/loan-products', can('loanproducts.propose'), wrap(async (req, res) => {
    const action = ['create', 'update', 'stop', 'resume'].includes(req.body.action) ? req.body.action : null;
    if (!action) throw bad('INVALID_ACTION', 'Chọn việc cần đề xuất');
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập lý do đề xuất (ít nhất 10 ký tự)');

    let payload, summary;
    if (action === 'create') {
        if (!KINDS[req.body.kind]) throw bad('INVALID_PRODUCT', 'Chọn loại hồ sơ của sản phẩm');
        const t = termsOf(req.body);
        const same = await db.query('SELECT 1 FROM loan_products WHERE lower(name) = lower($1)', [t.name]);
        if (same.rows.length) throw conflict('NAME_EXISTS', 'Đã có sản phẩm vay trùng tên');
        payload = { action, kind: req.body.kind, ...t };
        summary = `Thêm sản phẩm vay "${t.name}": ${t.rate}%/năm, ${t.terms.join('/')} tháng, ${money(t.min)} – ${money(t.max)} VND`;
    } else {
        const cur = (await db.query('SELECT * FROM loan_products WHERE key = $1', [v.str(req.body.key)])).rows[0];
        if (!cur) throw notFound('Không tìm thấy sản phẩm vay');
        const dup = await db.query(`SELECT 1 FROM approvals WHERE type = 'loan_product' AND status = 'pending' AND payload->>'key' = $1`, [cur.key]);
        if (dup.rows.length) throw conflict('ALREADY_PENDING', 'Sản phẩm này đang có một đề xuất chờ duyệt');
        if (action === 'update') {
            const t = termsOf(req.body);
            const old = { name: cur.name, rate: Number(cur.rate), terms: cur.terms, min: cur.min_amount, max: cur.max_amount };
            if (JSON.stringify(old) === JSON.stringify(t)) throw bad('NOTHING_TO_UPDATE', 'Điều kiện sản phẩm không thay đổi');
            payload = { action, key: cur.key, ...t, old };
            summary = `Sửa sản phẩm vay "${cur.name}": lãi suất ${old.rate}% → ${t.rate}%/năm, kỳ hạn ${t.terms.join('/')} tháng, ${money(t.min)} – ${money(t.max)} VND`;
        } else {
            if (action === 'stop' && cur.status !== 'active') throw bad('NOTHING_TO_UPDATE', 'Sản phẩm đã ngừng từ trước');
            if (action === 'resume' && cur.status === 'active') throw bad('NOTHING_TO_UPDATE', 'Sản phẩm đang nhận hồ sơ');
            payload = { action, key: cur.key, name: cur.name };
            summary = `${action === 'stop' ? 'Ngừng nhận hồ sơ mới' : 'Mở lại'} sản phẩm vay "${cur.name}"`;
        }
    }
    const a = await approvals.create(req, { type: 'loan_product', level: 'director', note, summary, payload });
    res.status(201).json({ approvalCode: a.code });
}));

module.exports = { router, KINDS };
