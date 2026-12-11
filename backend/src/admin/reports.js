/** Báo cáo cuối ngày, đối soát sổ cái, chất lượng dư nợ. */
const express = require('express');
const db = require('../db');
const loans = require('../routes/loans');
const scoring = require('../services/scoring');
const { can } = require('./rbac');
const { todayVN, sendCsv, log } = require('./util');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use('/reports', can('reports.view'));

const TYPE = { transfer: 'Chuyển khoản', bill: 'Thanh toán hoá đơn', topup: 'Nạp điện thoại', savings: 'Tiết kiệm', bonus: 'Tặng thưởng',
    loan: 'Khoản vay', wallet: 'Ví điện tử', refund: 'Hoàn tiền', cashback: 'Hoàn tiền ưu đãi', card: 'Thẻ' };

/**
 * Gom số liệu báo cáo cuối ngày cho 1 ngày (theo giờ Việt Nam): giao dịch theo loại và chiều, khách hàng mới, eKYC,
 * giải ngân, tra soát, cảnh báo, phê duyệt, giao dịch thẻ tín dụng, và các việc hệ thống tự làm trong ngày. 10 câu
 * truy vấn độc lập nên chạy song song bằng Promise.all.
 * Riêng position (tổng tiền gửi, dư nợ...) là số tại THỜI ĐIỂM LẬP báo cáo, không phải số cuối ngày được chọn: xem
 * báo cáo ngày cũ thì phần này vẫn là số hiện tại.
 */
async function daily(date) {
    const from = `${date}T00:00:00+07:00`, to = `${date}T23:59:59.999+07:00`;
    const one = async (sql, p = [from, to]) => (await db.query(sql, p)).rows[0];
    const [tx, cust, ekyc, disb, cases, alerts, appr, now, auto, cardTx] = await Promise.all([
        db.query(`SELECT type, direction, COUNT(*)::int AS count, COALESCE(SUM(amount), 0)::bigint AS amount, COALESCE(SUM(fee), 0)::bigint AS fee
            FROM transactions WHERE created_at BETWEEN $1 AND $2 GROUP BY type, direction ORDER BY type, direction`, [from, to]),
        one(`SELECT COUNT(*)::int AS n FROM users WHERE created_at BETWEEN $1 AND $2`),
        one(`SELECT COUNT(*) FILTER (WHERE status = 'approved')::int AS approved, COUNT(*) FILTER (WHERE status = 'rejected')::int AS rejected
            FROM ekyc_requests WHERE reviewed_at BETWEEN $1 AND $2`),
        one(`SELECT COUNT(*)::int AS n, COALESCE(SUM(amount), 0)::bigint AS amount FROM loans WHERE disbursed_at BETWEEN $1 AND $2`),
        one(`SELECT COUNT(*) FILTER (WHERE created_at BETWEEN $1 AND $2)::int AS opened, COUNT(*) FILTER (WHERE resolved_at BETWEEN $1 AND $2)::int AS closed,
            COALESCE(SUM(refund_amount) FILTER (WHERE updated_at BETWEEN $1 AND $2), 0)::bigint AS refunded FROM cases`),
        one(`SELECT COUNT(*)::int AS raised, COUNT(*) FILTER (WHERE status = 'confirmed')::int AS confirmed FROM alerts WHERE created_at BETWEEN $1 AND $2`),
        one(`SELECT COUNT(*) FILTER (WHERE status = 'approved')::int AS approved, COUNT(*) FILTER (WHERE status = 'rejected')::int AS rejected
            FROM approvals WHERE decided_at BETWEEN $1 AND $2`),
        one(`SELECT (SELECT COALESCE(SUM(balance), 0) FROM accounts)::bigint AS deposits,
            (SELECT COALESCE(SUM(amount), 0) FROM savings WHERE status = 'open')::bigint AS savings,
            (SELECT COALESCE(SUM(amount - paid_principal), 0) FROM loans WHERE status = 'active')::bigint AS outstanding,
            (SELECT COUNT(*) FROM users)::int AS customers,
            (SELECT COALESCE(SUM(credit_used), 0) FROM cards WHERE product = 'platinum' AND status <> 'closed')::bigint AS card_debt,
            (SELECT COUNT(*) FROM card_statements WHERE status = 'overdue')::int AS cards_overdue`, []),
        // Việc hệ thống tự làm trong ngày: tự động thanh toán hoá đơn, trả lãi / đáo hạn tiết kiệm, chốt sao kê thẻ
        one(`SELECT (SELECT COUNT(*) FROM transactions WHERE type = 'bill' AND channel = 'auto' AND created_at BETWEEN $1 AND $2)::int AS autopay_paid,
            (SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE type = 'bill' AND channel = 'auto' AND created_at BETWEEN $1 AND $2)::bigint AS autopay_amount,
            (SELECT COUNT(*) FROM bill_autopay WHERE last_result = 'insufficient' AND last_run_at BETWEEN $1 AND $2)::int AS autopay_failed,
            (SELECT COUNT(*) FROM transactions WHERE type = 'savings' AND channel = 'auto' AND created_at BETWEEN $1 AND $2)::int AS savings_credits,
            (SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE type = 'savings' AND channel = 'auto' AND created_at BETWEEN $1 AND $2)::bigint AS savings_amount,
            (SELECT COUNT(*) FROM card_statements WHERE created_at BETWEEN $1 AND $2)::int AS statements`),
        db.query(`SELECT kind, COUNT(*)::int AS count, COALESCE(SUM(amount), 0)::bigint AS amount FROM card_transactions
            WHERE created_at BETWEEN $1 AND $2 GROUP BY kind ORDER BY kind`, [from, to])
    ]);
    const CARD_KIND = { purchase: 'Chi tiêu thẻ tín dụng', payment: 'Thu nợ thẻ tín dụng', interest: 'Lãi thẻ tín dụng', fee: 'Phí chậm trả thẻ' };
    const lines = tx.rows.map((r) => ({ type: r.type, typeName: TYPE[r.type] || r.type, direction: r.direction, count: r.count, amount: r.amount, fee: r.fee }));
    return {
        date, lines,
        totalIn: lines.filter((l) => l.direction === 'in').reduce((s, l) => s + l.amount, 0),
        totalOut: lines.filter((l) => l.direction === 'out').reduce((s, l) => s + l.amount, 0),
        txCount: lines.reduce((s, l) => s + l.count, 0),
        newCustomers: cust.n, ekyc, disbursed: disb, cases, alerts, approvals: appr,
        automation: auto, cardLines: cardTx.rows.map((r) => ({ kind: r.kind, kindName: CARD_KIND[r.kind] || r.kind, count: r.count, amount: r.amount })),
        position: now   // số liệu tại thời điểm lập báo cáo
    };
}

// GET /admin/reports/daily?date=&format=csv — báo cáo cuối ngày, xem trên web hoặc tải CSV (việc tải về có ghi nhật
// ký)
router.get('/reports/daily', wrap(async (req, res) => {
    const date = /^\d{4}-\d{2}-\d{2}$/.test(req.query.date || '') ? req.query.date : todayVN();
    const d = await daily(date);
    if (req.query.format !== 'csv') return res.json(d);
    await log(req, 'EXPORT_REPORT', null, 'Báo cáo cuối ngày ' + date);
    sendCsv(res, `bao-cao-ngay-${date}.csv`, ['Chỉ tiêu', 'Chiều', 'Số giao dịch', 'Giá trị (VND)'], [
        ...d.lines.map((l) => [l.typeName, l.direction === 'in' ? 'Ghi có' : 'Ghi nợ', l.count, l.amount]),
        ['Tổng ghi có', '', '', d.totalIn], ['Tổng ghi nợ', '', '', d.totalOut],
        ['Khách hàng mới', '', d.newCustomers, ''], ['eKYC duyệt / từ chối', '', `${d.ekyc.approved} / ${d.ekyc.rejected}`, ''],
        ['Giải ngân', '', d.disbursed.n, d.disbursed.amount], ['Phiếu tra soát mở / đóng', '', `${d.cases.opened} / ${d.cases.closed}`, d.cases.refunded],
        ['Cảnh báo phát sinh / xác nhận', '', `${d.alerts.raised} / ${d.alerts.confirmed}`, ''],
        ['Tổng tiền gửi thanh toán', '', '', d.position.deposits], ['Tổng tiền gửi tiết kiệm', '', '', d.position.savings],
        ['Tổng dư nợ cho vay', '', '', d.position.outstanding], ['Tổng dư nợ thẻ tín dụng', '', '', d.position.card_debt],
        ...d.cardLines.map((l) => [l.kindName, '', l.count, l.amount]),
        ['Hoá đơn tự động thanh toán (thành công)', '', d.automation.autopay_paid, d.automation.autopay_amount],
        ['Hoá đơn tự động thanh toán (thiếu tiền)', '', d.automation.autopay_failed, ''],
        ['Tiết kiệm: trả lãi / đáo hạn tự động', '', d.automation.savings_credits, d.automation.savings_amount],
        ['Sao kê thẻ tín dụng chốt trong ngày', '', d.automation.statements, '']
    ]);
}));

/**
 * Đối soát sổ cái: với từng tài khoản, số dư sau mỗi bút toán phải bằng số dư sau bút toán liền trước cộng/trừ đúng số tiền,
 * và số dư hiện tại phải bằng số dư sau bút toán cuối cùng. Lệch ở đâu là có can thiệp ngoài luồng hoặc lỗi hệ thống.
 */
router.get('/reports/reconciliation', wrap(async (req, res) => {
    const chain = await db.query(`
        WITH x AS (
            SELECT t.id, t.code, t.account_id, t.direction, t.amount, t.balance_after, t.created_at,
                LAG(t.balance_after) OVER (PARTITION BY t.account_id ORDER BY t.id) AS prev
            FROM transactions t)
        SELECT x.*, a.account_no, u.full_name FROM x JOIN accounts a ON a.id = x.account_id JOIN users u ON u.id = a.user_id
        WHERE x.prev IS NOT NULL AND x.balance_after <> x.prev + CASE WHEN x.direction = 'in' THEN x.amount ELSE -x.amount END
        ORDER BY x.id DESC LIMIT 200`);
    const last = await db.query(`
        SELECT a.id, a.account_no, a.balance, u.full_name, l.balance_after AS ledger_balance, l.code
        FROM accounts a JOIN users u ON u.id = a.user_id
        JOIN LATERAL (SELECT balance_after, code FROM transactions t WHERE t.account_id = a.id ORDER BY t.id DESC LIMIT 1) l ON true
        WHERE a.balance <> l.balance_after`);
    const stat = (await db.query(`SELECT (SELECT COUNT(*) FROM accounts)::int AS accounts, (SELECT COUNT(*) FROM transactions)::int AS entries,
        (SELECT COALESCE(SUM(balance), 0) FROM accounts)::bigint AS total`)).rows[0];
    const result = {
        checkedAt: new Date(), accounts: stat.accounts, entries: stat.entries, totalBalance: stat.total,
        ok: chain.rows.length === 0 && last.rows.length === 0,
        brokenEntries: chain.rows.map((r) => ({ txCode: r.code, accountNo: r.account_no, fullName: r.full_name, createdAt: r.created_at,
            expected: r.prev + (r.direction === 'in' ? r.amount : -r.amount), actual: r.balance_after })),
        balanceMismatches: last.rows.map((r) => ({ accountNo: r.account_no, fullName: r.full_name, balance: r.balance, ledgerBalance: r.ledger_balance, lastTx: r.code }))
    };
    await log(req, 'RUN_RECONCILIATION', null, result.ok ? `Khớp: ${stat.accounts} tài khoản, ${stat.entries} bút toán`
        : `LỆCH: ${result.brokenEntries.length} bút toán, ${result.balanceMismatches.length} tài khoản`);
    res.json(result);
}));

// Chất lượng dư nợ theo nhóm nợ 1–5
router.get('/reports/portfolio', wrap(async (req, res) => {
    const rows = (await db.query(`SELECT l.*, u.full_name FROM loans l JOIN users u ON u.id = l.user_id WHERE l.status = 'active'`)).rows;
    const groups = [1, 2, 3, 4, 5].map((g) => ({ group: g, name: scoring.GROUPS[g], count: 0, outstanding: 0 }));
    const overdue = [];
    for (const l of rows) {
        const s = loans.summary(l);
        const g = groups[s.debtGroup - 1];
        g.count++;
        g.outstanding += s.remainingPrincipal;
        if (s.overdueDays > 0) {
            overdue.push({ id: l.id, code: l.code, userId: l.user_id, fullName: l.full_name, outstanding: s.remainingPrincipal,
                overdueDays: s.overdueDays, lateFee: s.lateFee, group: s.debtGroup, dueDate: s.next.dueDate, dueAmount: s.next.total });
        }
    }
    const total = groups.reduce((s, g) => s + g.outstanding, 0);
    const bad = groups.filter((g) => g.group >= 3).reduce((s, g) => s + g.outstanding, 0);
    res.json({ groups, total, loans: rows.length, badDebt: bad, badDebtRatio: total ? Number((bad / total).toFixed(4)) : 0,
        overdue: overdue.sort((a, b) => b.overdueDays - a.overdueDays) });
}));

module.exports = { router };
