/**
 * Duyệt 2 lớp (người lập – người duyệt): thao tác có rủi ro không được 1 người tự làm trọn.
 * Luồng: người lập gọi create() → 1 dòng trong bảng approvals ở trạng thái pending, CHƯA có gì xảy ra với dữ liệu
 * thật → người duyệt (khác người lập, đủ cấp) gọi decide() → chấp thuận thì hàm tương ứng trong EXEC mới chạy và thay
 * đổi dữ liệu.
 * Mọi thứ cần để thực hiện được cất sẵn trong cột payload lúc lập (quyết định, lý do, hạn mức, nội dung thông
 * báo...). Người duyệt chỉ đồng ý hoặc từ chối đúng nội dung đó, không sửa được.
 * Thêm 1 loại việc cần duyệt: thêm tên vào TYPES, viết hàm cùng tên trong EXEC, rồi ở API của người lập gọi
 * approvals.create({ type, payload, ... }).
 */
const crypto = require('crypto');
const db = require('../db');
const params = require('./params');
const rbac = require('./rbac');
const audit = require('./audit');
const notify = require('../services/notify');
const ledger = require('../services/ledger');
const cards = require('../routes/cards');
const loans = require('../routes/loans');
const loanProducts = require('../services/loanProducts');
const { money, txCode } = require('../utils/format');
const { bad, forbidden, notFound, conflict } = require('../utils/errors');

const TYPES = {
    loan_decision: 'Quyết định hồ sơ vay',
    credit_decision: 'Quyết định hồ sơ thẻ tín dụng',
    customer_unlock: 'Mở khoá tài khoản khách hàng',
    refund: 'Hoàn tiền tra soát',
    broadcast: 'Gửi thông báo hàng loạt',
    promotion: 'Phát hành chương trình ưu đãi',
    param_change: 'Thay đổi tham số hệ thống',
    loan_product: 'Thay đổi danh mục sản phẩm vay'
};

/** Cấp duyệt theo giá trị: vượt hạn mức của Kiểm soát viên thì phải lên Giám đốc chi nhánh. */
async function levelFor(amount) {
    return amount > await params.get('approval.supervisor_limit') ? 'director' : 'supervisor';
}

/**
 * Nhân viên này có được duyệt yêu cầu a không: còn đang chờ, không phải do chính mình lập, có quyền duyệt, và yêu cầu
 * cấp giám đốc thì chỉ giám đốc duyệt. Dùng để web biết có hiện nút Duyệt hay không; decide() vẫn kiểm tra lại từng
 * điều kiện.
 */
function canDecide(staff, a) {
    if (a.status !== 'pending' || String(a.maker_id) === String(staff.id) || !rbac.has(staff, 'approvals.decide')) return false;
    return a.level === 'director' ? staff.role === 'director' : true;
}

/** Yêu cầu trả cho web, kèm 2 cờ tính theo người đang xem: canDecide (được duyệt không) và mine (do mình lập). */
function toJson(a, staff) {
    return {
        id: a.id, code: a.code, type: a.type, typeName: TYPES[a.type] || a.type, status: a.status, level: a.level,
        levelName: rbac.ROLES[a.level], makerId: a.maker_id, makerName: a.maker_name, makerRole: rbac.ROLES[a.maker_role] || a.maker_role,
        checkerName: a.checker_name, userId: a.user_id, customerName: a.customer_name, refType: a.ref_type, refId: a.ref_id,
        amount: a.amount, summary: a.summary, payload: a.payload, makerNote: a.maker_note, checkerNote: a.checker_note,
        createdAt: a.created_at, decidedAt: a.decided_at, canDecide: staff ? canDecide(staff, a) : false,
        mine: staff ? String(a.maker_id) === String(staff.id) : false
    };
}

const SELECT = `SELECT a.*, m.full_name AS maker_name, m.role AS maker_role, k.full_name AS checker_name, u.full_name AS customer_name
    FROM approvals a JOIN staff m ON m.id = a.maker_id LEFT JOIN staff k ON k.id = a.checker_id LEFT JOIN users u ON u.id = a.user_id`;

/**
 * Lập yêu cầu chờ duyệt. Cấp duyệt tự tính theo số tiền (levelFor) trừ khi nơi gọi chỉ định. CSDL có chỉ mục UNIQUE
 * chặn 2 yêu cầu đang chờ cho cùng 1 hồ sơ (lỗi 23505 → ALREADY_PENDING). Việc lập yêu cầu cũng được ghi nhật ký.
 */
async function create(req, { type, userId = null, refType = null, refId = null, amount = 0, summary, payload = {}, note = null, level = null }) {
    const vn = new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(2, 10).replace(/-/g, '');
    // Mã yêu cầu = ngày + 4 số ngẫu nhiên nên trong 1 ngày có thể trùng: trùng thì bốc số khác
    let code;
    for (let i = 0; i < 10; i++) {
        code = `PD${vn}-${crypto.randomInt(1000, 10000)}`;
        if (!(await db.query('SELECT 1 FROM approvals WHERE code = $1', [code])).rows.length) break;
    }
    let row;
    try {
        row = (await db.query(
            `INSERT INTO approvals (code, type, level, maker_id, user_id, ref_type, ref_id, amount, summary, payload, maker_note)
             VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) RETURNING *`,
            [code, type, level || await levelFor(amount), req.staff.id, userId, refType, refId, amount, summary.slice(0, 300), payload,
                note ? String(note).slice(0, 500) : null])).rows[0];
    } catch (e) {
        if (e.code === '23505') throw conflict('ALREADY_PENDING', 'Hồ sơ này đang có một yêu cầu chờ phê duyệt');
        throw e;
    }
    await audit.write({ staff: req.staff, ip: req.ip }, 'REQUEST_' + type.toUpperCase(), 'approval:' + code, summary, { after: payload });
    return row;
}

/**
 * Việc hệ thống thực hiện khi yêu cầu được chấp thuận, mỗi loại 1 hàm, tên hàm trùng type của yêu cầu. Hàm nhận
 * client c của transaction trong decide(), yêu cầu a và người duyệt; trả về 1 câu mô tả kết quả để hiện cho người
 * duyệt và ghi nhật ký.
 * Các hàm đều tự kiểm tra lại trạng thái hiện tại của đối tượng (hồ sơ còn pending, tài khoản còn khoá, phiếu chưa
 * hoàn tiền...) vì từ lúc lập tới lúc duyệt có thể đã có thay đổi. Điều kiện không còn đúng thì ném lỗi, cả
 * transaction ROLLBACK và yêu cầu vẫn ở trạng thái chờ.
 */
const EXEC = {
    async loan_decision(c, a, checker) {
        if (a.payload.decision === 'approve') {
            const l = await loans.disburse(c, a.ref_id, checker);
            return `Đã giải ngân ${money(l.amount)} VND cho khoản vay ${l.code}`;
        }
        const l = (await c.query(`UPDATE loans SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now()
            WHERE id = $1 AND status = 'pending' RETURNING *`, [a.ref_id, a.payload.reason, checker.id])).rows[0];
        if (!l) throw bad('NOT_PENDING', 'Hồ sơ vay không còn ở trạng thái chờ duyệt');
        await notify.add(c, l.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ vay chưa được duyệt', body: `Hồ sơ ${l.code}: ${a.payload.reason}` });
        return `Đã từ chối hồ sơ vay ${l.code}`;
    },

    async credit_decision(c, a, checker) {
        const app = (await c.query('SELECT * FROM credit_applications WHERE id = $1 FOR UPDATE', [a.ref_id])).rows[0];
        if (!app) throw notFound('Không tìm thấy hồ sơ thẻ');
        if (app.status !== 'pending') throw bad('NOT_PENDING', 'Hồ sơ thẻ đã được xử lý');
        if (a.payload.decision === 'approve') {
            const limit = Number(a.payload.limit);
            const card = await cards.issue(c, app.user_id, 'platinum', { physical: true, creditLimit: limit });
            await c.query(`UPDATE credit_applications SET status = 'approved', approved_limit = $2, card_id = $3, reviewed_by = $4, reviewed_at = now()
                WHERE id = $1`, [app.id, limit, card.id, checker.id]);
            await notify.add(c, app.user_id, { type: 'system', icon: 'gift', title: 'Thẻ tín dụng đã được phê duyệt',
                body: `Thẻ Visa Platinum ${cards.masked(card.number)} hạn mức ${money(limit)} VND đã sẵn sàng trong mục Thẻ.` });
            return `Đã phát hành thẻ tín dụng hạn mức ${money(limit)} VND (hồ sơ ${app.code})`;
        }
        await c.query(`UPDATE credit_applications SET status = 'rejected', reason = $2, reviewed_by = $3, reviewed_at = now() WHERE id = $1`,
            [app.id, a.payload.reason, checker.id]);
        await notify.add(c, app.user_id, { type: 'system', icon: 'alert', title: 'Hồ sơ thẻ tín dụng chưa được duyệt', body: `Hồ sơ ${app.code}: ${a.payload.reason}` });
        return `Đã từ chối hồ sơ thẻ ${app.code}`;
    },

    async customer_unlock(c, a) {
        const r = await c.query(`UPDATE users SET status = 'active', lock_reason = NULL, login_failed = 0, login_locked_until = NULL,
            pin_failed = 0, pin_locked_until = NULL, updated_at = now() WHERE id = $1 AND status = 'locked' RETURNING id`, [a.user_id]);
        if (!r.rows.length) throw bad('NOT_LOCKED', 'Tài khoản không ở trạng thái khoá');
        await notify.add(c, a.user_id, { type: 'system', icon: 'shield', title: 'Tài khoản đã được mở khoá',
            body: 'Tài khoản của bạn đã hoạt động trở lại. Nếu cần hỗ trợ, vui lòng gọi 1900 1234.' });
        return 'Đã mở khoá tài khoản khách hàng';
    },

    async refund(c, a, checker) {
        const cs = (await c.query('SELECT * FROM cases WHERE id = $1 FOR UPDATE', [a.ref_id])).rows[0];
        if (!cs) throw notFound('Không tìm thấy phiếu tra soát');
        if (cs.refund_amount > 0) throw bad('ALREADY_REFUNDED', 'Phiếu tra soát này đã được hoàn tiền');
        const acc = await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [cs.user_id])).rows[0].id);
        const tx = await ledger.post(c, acc, {
            code: txCode('RF'), direction: 'in', amount: a.amount, type: 'refund', channel: 'system',
            counterpartyName: 'BANKING APP - HOAN TIEN', note: `Hoan tien tra soat ${cs.code}`, category: 'Thu nhập'
        });
        await notify.balanceChange(c, cs.user_id, tx);
        await c.query(`UPDATE cases SET refund_amount = $2, updated_at = now() WHERE id = $1`, [cs.id, a.amount]);
        await c.query(`INSERT INTO case_events (case_id, actor, staff_id, staff_name, body) VALUES ($1, 'system', $2, $3, $4)`,
            [cs.id, checker.id, checker.full_name, `Ngân hàng đã hoàn ${money(a.amount)} VND vào tài khoản (mã giao dịch ${tx.code}).`]);
        return `Đã hoàn ${money(a.amount)} VND cho phiếu ${cs.code}`;
    },

    async broadcast(c, a) {
        const p = a.payload;
        const r = await c.query(`INSERT INTO notifications (user_id, type, title, body, icon)
            SELECT id, $1, $2, $3, $4 FROM users WHERE status = 'active'`, [p.type, p.title, p.body, p.type === 'promo' ? 'gift' : 'info']);
        return `Đã gửi thông báo tới ${r.rowCount} khách hàng`;
    },

    async promotion(c, a, checker) {
        const p = a.payload;
        const code = 'UD' + a.code.slice(2).replace('-', '');
        const w = p.reward || {};   // chương trình không hoàn tiền thì 4 cột này để trống
        await c.query(
            `INSERT INTO promotions (code, title, summary, body, category, starts_on, ends_on, created_by, approved_by,
                apply_to, percent, max_per_tx, per_customer, budget)
             VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14)`,
            [code, p.title, p.summary, p.body, p.category, p.startsOn, p.endsOn, a.maker_id, checker.id,
                w.applyTo || null, w.percent || null, w.maxPerTx || null, w.perCustomer || null, w.budget || null]);
        let sent = 0;
        if (p.notify) {
            sent = (await c.query(`INSERT INTO notifications (user_id, type, title, body, icon)
                SELECT id, 'promo', $1, $2, 'gift' FROM users WHERE status = 'active'`, [p.title, p.summary])).rowCount;
        }
        return `Đã phát hành ưu đãi ${code}` + (sent ? ` và gửi thông báo tới ${sent} khách hàng` : '');
    },

    /**
     * Ghi thay đổi danh mục sản phẩm vay rồi nạp lại danh mục trong bộ nhớ để app thấy ngay. Sản phẩm thêm mới lấy mã
     * sp3, sp4... từ sequence. Sửa điều kiện chỉ áp dụng cho hồ sơ nộp sau, khoản vay đã có giữ nguyên lãi suất cũ.
     */
    async loan_product(c, a, checker) {
        const p = a.payload;
        let msg;
        if (p.action === 'create') {
            const key = 'sp' + (await c.query(`SELECT nextval('loan_product_seq') AS n`)).rows[0].n;
            await c.query(`INSERT INTO loan_products (key, kind, name, rate, terms, min_amount, max_amount, created_by, approved_by)
                VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9)`, [key, p.kind, p.name, p.rate, p.terms, p.min, p.max, a.maker_id, checker.id]);
            msg = `Đã thêm sản phẩm vay "${p.name}" (mã ${key})`;
        } else if (p.action === 'update') {
            const r = await c.query(`UPDATE loan_products SET name = $2, rate = $3, terms = $4, min_amount = $5, max_amount = $6,
                created_by = $7, approved_by = $8, updated_at = now() WHERE key = $1`, [p.key, p.name, p.rate, p.terms, p.min, p.max, a.maker_id, checker.id]);
            if (!r.rowCount) throw notFound('Không tìm thấy sản phẩm vay');
            msg = `Đã cập nhật sản phẩm vay "${p.name}"`;
        } else {
            const r = await c.query(`UPDATE loan_products SET status = $2, created_by = $3, approved_by = $4, updated_at = now() WHERE key = $1`,
                [p.key, p.action === 'stop' ? 'stopped' : 'active', a.maker_id, checker.id]);
            if (!r.rowCount) throw notFound('Không tìm thấy sản phẩm vay');
            msg = p.action === 'stop' ? `Đã ngừng nhận hồ sơ mới cho "${p.name}"` : `Đã mở lại sản phẩm "${p.name}"`;
        }
        await loanProducts.reload(c);
        return msg;
    },

    async param_change(c, a, checker) {
        await params.set(c, a.payload.key, a.payload.value, checker.id);
        return `Đã đổi tham số ${a.payload.key}: ${a.payload.old} → ${a.payload.value}`;
    }
};

/**
 * Người duyệt quyết định. Từ chối bắt buộc có lý do.
 * Trong 1 transaction: khoá dòng yêu cầu (2 người duyệt bấm cùng lúc thì người sau thấy "đã được xử lý"), kiểm tra
 * lại nguyên tắc 4 mắt (không tự duyệt yêu cầu của mình), quyền và cấp duyệt, rồi nếu chấp thuận thì chạy EXEC ngay
 * tại đây. Việc thực hiện và việc đổi trạng thái yêu cầu vì thế luôn cùng thành công hoặc cùng huỷ, không có cảnh "đã
 * duyệt nhưng chưa giải ngân".
 */
async function decide(req, id, approve, note) {
    const checker = req.staff;
    const cleanNote = note ? String(note).trim().slice(0, 500) : null;
    if (!approve && !cleanNote) throw bad('REASON_REQUIRED', 'Nhập lý do không chấp thuận để người lập biết cần sửa gì');
    const out = await db.tx(async (c) => {
        const a = (await c.query('SELECT * FROM approvals WHERE id = $1 FOR UPDATE', [id])).rows[0];
        if (!a) throw notFound('Không tìm thấy yêu cầu');
        if (a.status !== 'pending') throw bad('NOT_PENDING', 'Yêu cầu này đã được xử lý');
        if (String(a.maker_id) === String(checker.id)) throw forbidden('FOUR_EYES', 'Không được tự duyệt yêu cầu do chính mình lập');
        if (!rbac.has(checker, 'approvals.decide')) throw forbidden('NO_PERMISSION', 'Chức danh của bạn không có quyền phê duyệt');
        if (a.level === 'director' && checker.role !== 'director') {
            throw forbidden('ABOVE_LIMIT', 'Yêu cầu vượt hạn mức phê duyệt của Kiểm soát viên, cần Giám đốc chi nhánh duyệt');
        }
        const result = approve ? await EXEC[a.type](c, a, checker) : null;
        const r = await c.query(`UPDATE approvals SET status = $2, checker_id = $3, checker_note = $4, decided_at = now() WHERE id = $1 RETURNING *`,
            [id, approve ? 'approved' : 'rejected', checker.id, cleanNote]);
        return { a: r.rows[0], result };
    });
    await audit.write({ staff: checker, ip: req.ip }, (approve ? 'APPROVE_' : 'DECLINE_') + out.a.type.toUpperCase(), 'approval:' + out.a.code,
        approve ? out.result : cleanNote, { after: out.a.payload });
    return out;
}

module.exports = { TYPES, SELECT, create, decide, toJson, canDecide, levelFor };
