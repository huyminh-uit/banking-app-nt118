/**
 * Giám sát giao dịch đáng ngờ: bộ quy tắc chạy nền quét các giao dịch mới, sinh cảnh báo cho bộ phận tuân thủ xem xét.
 * Cảnh báo không tự chặn giao dịch; người xử lý quyết định bỏ qua hay xác nhận rủi ro (và có thể phong toả tài khoản).
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const params = require('./params');
const { lockCustomer } = require('./customers');
const { can, has } = require('./rbac');
const { intParam, log } = require('./util');
const { money } = require('../utils/format');
const { bad, notFound } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const RULES = {
    large_tx: 'Giao dịch giá trị lớn',
    velocity: 'Chuyển tiền dồn dập',
    structuring: 'Chia nhỏ giao dịch sát ngưỡng xác thực',
    new_account: 'Tài khoản mới mở nhận tiền lớn'
};
const STATE_KEY = 'alerts.last_tx';
const FACE_THRESHOLD = 10000000;

/**
 * Tạo 1 cảnh báo cho giao dịch t. Mỗi cặp (quy tắc, giao dịch) chỉ có 1 cảnh báo nhờ ON CONFLICT DO NOTHING, nên quét
 * lại giao dịch cũ cũng không sinh trùng.
 */
async function raise(rule, severity, t, detail) {
    await db.query(`INSERT INTO alerts (rule, severity, user_id, tx_id, detail) VALUES ($1,$2,$3,$4,$5) ON CONFLICT (rule, tx_id) DO NOTHING`,
        [rule, severity, t.user_id, t.id, detail.slice(0, 500)]);
}

/** Đã có cảnh báo cùng loại cho khách này trong `hours` giờ gần đây chưa (tránh báo trùng). */
async function recent(rule, userId, hours) {
    const r = await db.query(`SELECT 1 FROM alerts WHERE rule = $1 AND user_id = $2 AND created_at > now() - ($3 || ' hours')::interval LIMIT 1`,
        [rule, userId, String(hours)]);
    return r.rows.length > 0;
}

/**
 * Chạy 4 quy tắc trên 1 giao dịch chuyển khoản. p là các ngưỡng lấy từ tham số hệ thống.
 * Tiền đi: (1) 1 lệnh giá trị lớn; (2) chuyển dồn dập: nhiều lệnh trong vài phút; (3) chia nhỏ: nhiều lệnh 9–10 triệu
 * trong 24 giờ, tức sát ngay dưới ngưỡng phải quét khuôn mặt.
 * Tiền về: (4) tài khoản mới mở nhận tổng tiền lớn trong 24 giờ.
 * Quy tắc 2, 3, 4 có thêm điều kiện !recent(...) để mỗi khách chỉ bị báo 1 lần trong 1 khoảng thời gian, không thì 10
 * lệnh liên tiếp sinh 6 cảnh báo giống nhau.
 */
async function evaluate(t, p) {
    if (t.direction === 'out' && t.type === 'transfer') {
        if (t.amount >= p.large) {
            await raise('large_tx', 'high', t, `Chuyển ${money(t.amount)} VND tới ${t.counterparty_name || t.counterparty_account} (ngưỡng ${money(p.large)} VND)`);
        }
        const burst = (await db.query(`SELECT COUNT(*)::int AS n, COALESCE(SUM(amount), 0)::bigint AS total FROM transactions
            WHERE account_id = $1 AND direction = 'out' AND type = 'transfer' AND created_at <= $2 AND created_at > $2::timestamptz - ($3 || ' minutes')::interval`,
            [t.account_id, t.created_at, String(p.velMin)])).rows[0];
        if (burst.n >= p.velCount && !(await recent('velocity', t.user_id, 1))) {
            await raise('velocity', 'medium', t, `${burst.n} lệnh chuyển đi trong ${p.velMin} phút, tổng ${money(burst.total)} VND`);
        }
        if (t.amount >= FACE_THRESHOLD * 0.9 && t.amount <= FACE_THRESHOLD) {
            const near = (await db.query(`SELECT COUNT(*)::int AS n, COALESCE(SUM(amount), 0)::bigint AS total FROM transactions
                WHERE account_id = $1 AND direction = 'out' AND type = 'transfer' AND amount BETWEEN $3 AND $4
                AND created_at <= $2 AND created_at > $2::timestamptz - interval '24 hours'`,
                [t.account_id, t.created_at, FACE_THRESHOLD * 0.9, FACE_THRESHOLD])).rows[0];
            if (near.n >= p.structCount && !(await recent('structuring', t.user_id, 24))) {
                await raise('structuring', 'medium', t,
                    `${near.n} giao dịch 9–10 triệu trong 24 giờ, tổng ${money(near.total)} VND (dấu hiệu chia nhỏ để không phải xác thực khuôn mặt)`);
            }
        }
    }
    if (t.direction === 'in' && t.type === 'transfer') {
        const ageDays = (new Date(t.created_at).getTime() - new Date(t.user_created).getTime()) / 86400000;
        if (ageDays <= p.newDays) {
            const inflow = (await db.query(`SELECT COALESCE(SUM(amount), 0)::bigint AS total FROM transactions
                WHERE account_id = $1 AND direction = 'in' AND type = 'transfer' AND created_at <= $2 AND created_at > $2::timestamptz - interval '24 hours'`,
                [t.account_id, t.created_at])).rows[0].total;
            if (inflow >= p.newInflow && !(await recent('new_account', t.user_id, 24))) {
                await raise('new_account', 'medium', t, `Tài khoản mở ${Math.max(0, Math.floor(ageDays))} ngày nhận ${money(inflow)} VND trong 24 giờ`);
            }
        }
    }
}

let scanning = false;

/** Quét các giao dịch phát sinh sau lần quét trước. Trả về số giao dịch đã xét. */
async function scan() {
    if (scanning) return 0;
    scanning = true;
    try {
        const st = (await db.query('SELECT value FROM system_state WHERE key = $1', [STATE_KEY])).rows[0];
        if (!st) {
            // Lần đầu bật giám sát: bắt đầu từ thời điểm này, không cảnh báo ngược về quá khứ
            await db.query(`INSERT INTO system_state (key, value) SELECT $1, COALESCE(MAX(id), 0) FROM transactions ON CONFLICT DO NOTHING`, [STATE_KEY]);
            return 0;
        }
        const rows = (await db.query(`SELECT t.*, a.user_id, u.created_at AS user_created FROM transactions t
            JOIN accounts a ON a.id = t.account_id JOIN users u ON u.id = a.user_id WHERE t.id > $1 ORDER BY t.id LIMIT 500`, [st.value])).rows;
        if (!rows.length) return 0;
        const p = {
            large: await params.get('alert.large_tx'), velCount: await params.get('alert.velocity_count'), velMin: await params.get('alert.velocity_minutes'),
            structCount: await params.get('alert.structuring_count'), newDays: await params.get('alert.new_account_days'),
            newInflow: await params.get('alert.new_account_inflow')
        };
        for (const t of rows) await evaluate(t, p);
        await db.query('UPDATE system_state SET value = $2 WHERE key = $1', [STATE_KEY, rows[rows.length - 1].id]);
        return rows.length;
    } finally {
        scanning = false;
    }
}

/** Cảnh báo trả cho web. */
function alertJson(a) {
    return {
        id: a.id, rule: a.rule, ruleName: RULES[a.rule] || a.rule, severity: a.severity, userId: a.user_id, fullName: a.full_name,
        accountNo: a.account_no, customerStatus: a.customer_status, txId: a.tx_id, txCode: a.tx_code, txAmount: a.tx_amount, detail: a.detail,
        status: a.status, handledBy: a.handler, handledNote: a.handled_note, createdAt: a.created_at, handledAt: a.handled_at
    };
}

const router = express.Router();
router.use('/alerts', can('alerts.view'));

// GET /admin/alerts?status= — danh sách cảnh báo, mức cao xếp trước. canHandle cho web biết người đang xem có được xử
// lý không (chỉ bộ phận tuân thủ)
router.get('/alerts', wrap(async (req, res) => {
    const status = ['open', 'cleared', 'confirmed'].includes(req.query.status) ? req.query.status : 'open';
    const r = await db.query(`SELECT al.*, u.full_name, u.status AS customer_status, a.account_no, t.code AS tx_code, t.amount AS tx_amount, s.full_name AS handler
        FROM alerts al JOIN users u ON u.id = al.user_id JOIN accounts a ON a.user_id = u.id LEFT JOIN transactions t ON t.id = al.tx_id
        LEFT JOIN staff s ON s.id = al.handled_by WHERE al.status = $1
        ORDER BY (al.severity = 'high') DESC, al.id DESC LIMIT 300`, [status]);
    res.json({ items: r.rows.map(alertJson), canHandle: has(req.staff, 'alerts.handle'), rules: RULES });
}));

// Quét ngay (bình thường hệ thống tự quét mỗi 20 giây)
router.post('/alerts/scan', can('alerts.handle'), wrap(async (req, res) => {
    res.json({ scanned: await scan() });
}));

// Kết luận 1 cảnh báo: bỏ qua (hợp lệ) hoặc xác nhận rủi ro, có thể kèm phong toả tài khoản
router.post('/alerts/:id/resolve', can('alerts.handle'), wrap(async (req, res) => {
    const outcome = req.body.outcome === 'confirmed' ? 'confirmed' : req.body.outcome === 'cleared' ? 'cleared' : null;
    if (!outcome) throw bad('INVALID_OUTCOME', 'Chọn kết luận: hợp lệ hoặc xác nhận rủi ro');
    const note = v.str(req.body.note).slice(0, 500);
    if (note.length < 10) throw bad('NOTE_REQUIRED', 'Nhập căn cứ kết luận (ít nhất 10 ký tự)');
    const a = (await db.query(`UPDATE alerts SET status = $2, handled_by = $3, handled_note = $4, handled_at = now()
        WHERE id = $1 AND status = 'open' RETURNING *`, [intParam(req.params.id), outcome, req.staff.id, note])).rows[0];
    if (!a) throw notFound('Cảnh báo không tồn tại hoặc đã được xử lý');
    await log(req, outcome === 'confirmed' ? 'CONFIRM_ALERT' : 'CLEAR_ALERT', 'alert:' + a.id, `${RULES[a.rule]} – ${note}`);
    if (outcome === 'confirmed' && req.body.lockCustomer === true) {
        await lockCustomer(req, a.user_id, `Phong toả theo cảnh báo #${a.id}: ${RULES[a.rule]}`);
    }
    res.json({ ok: true });
}));

module.exports = { router, scan, RULES };
