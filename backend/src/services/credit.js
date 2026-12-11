/**
 * Thẻ tín dụng: chi tiêu làm tăng dư nợ thẻ (không trừ tài khoản thanh toán), chốt sao kê ngày 25 hằng tháng,
 * hạn thanh toán ngày 10 tháng sau (miễn lãi tối đa 45 ngày). Trả đủ dư nợ sao kê trước hạn thì không mất lãi; trả thiếu thì tính lãi trên phần còn nợ,
 * trả dưới mức tối thiểu thì thêm phí chậm trả và thẻ bị chặn chi tiêu cho tới khi trả đủ mức tối thiểu.
 */
const db = require('../db');
const ledger = require('./ledger');
const notify = require('./notify');
const { money, txCode } = require('../utils/format');
const { bad, forbidden, notFound } = require('../utils/errors');

const CLOSING_DAY = 25;        // ngày chốt sao kê
const DUE_DAY = 10;           // hạn thanh toán: ngày 10 của tháng sau ngày chốt
const REMIND_DAYS = 3;        // nhắc trước hạn 3 ngày nếu còn nợ sao kê
const MIN_RATE = 0.05;         // thanh toán tối thiểu 5% dư nợ sao kê
const MIN_FLOOR = 50000;
const APR = 28;                // lãi suất %/năm
const LATE_FEE_RATE = 0.04;    // phí chậm trả 4% số tối thiểu còn thiếu
const LATE_FEE_MIN = 50000;

/** Chỉ sản phẩm platinum là thẻ tín dụng. */
const isCredit = (card) => card.product === 'platinum';
/** 4 số cuối của thẻ. */
const last4 = (card) => card.number.slice(12);

/** Ngày theo giờ Việt Nam dạng YYYY-MM-DD. */
const vnDay = (d = new Date()) => new Date(new Date(d).getTime() + 7 * 3600 * 1000).toISOString().slice(0, 10);
/** Thời điểm cuối ngày (23:59:59.999) theo giờ Việt Nam của 1 ngày YYYY-MM-DD. */
const endOf = (day) => new Date(day + 'T23:59:59.999+07:00');
/** '2026-12-25' → '25/12/2026'. */
const dmy = (day) => day.split('-').reverse().join('/');

/** Cộng n ngày vào ngày dạng YYYY-MM-DD. Tính bằng UTC để không dính đổi giờ / múi giờ của máy chủ. */
function addDays(day, n) {
    const d = new Date(day + 'T00:00:00Z');
    d.setUTCDate(d.getUTCDate() + n);
    return d.toISOString().slice(0, 10);
}

/** Ngày chốt sao kê (ngày 25) của tháng m năm y. */
function closingOf(y, m) {
    return `${y}-${String(m).padStart(2, '0')}-${CLOSING_DAY}`;
}

/** Ngày chốt sao kê gần nhất đã qua hẳn (sang ngày 26 mới chốt kỳ kết thúc ngày 25). */
function lastClosed(today) {
    const [y, m, d] = today.split('-').map(Number);
    if (d > CLOSING_DAY) return closingOf(y, m);
    return m === 1 ? closingOf(y - 1, 12) : closingOf(y, m - 1);
}

/** Ngày chốt sao kê sắp tới: ngày 25 tháng này nếu chưa qua, không thì ngày 25 tháng sau. */
function nextClosing(today) {
    const [y, m, d] = today.split('-').map(Number);
    if (d <= CLOSING_DAY) return closingOf(y, m);
    return m === 12 ? closingOf(y + 1, 1) : closingOf(y, m + 1);
}

/** Hạn thanh toán của kỳ sao kê chốt ngày closing: ngày 10 tháng kế tiếp. */
function dueOf(closing) {
    const [y, m] = closing.split('-').map(Number);
    return `${m === 12 ? y + 1 : y}-${String(m === 12 ? 1 : m + 1).padStart(2, '0')}-${String(DUE_DAY).padStart(2, '0')}`;
}

/**
 * Số tiền thanh toán tối thiểu của 1 sao kê: 5% dư nợ, làm tròn LÊN nghìn đồng, không dưới 50.000đ. Dư nợ từ 50.000đ
 * trở xuống thì phải trả hết.
 */
function minDue(balance) {
    if (balance <= MIN_FLOOR) return balance;
    return Math.max(MIN_FLOOR, Math.ceil(balance * MIN_RATE / 1000) * 1000);
}

/**
 * Khoá dòng thẻ tín dụng (FOR UPDATE) trước khi đổi dư nợ, cùng lý do với khoá tài khoản ở sổ cái. userId = null dùng
 * cho job hệ thống (không cần kiểm tra chủ thẻ).
 */
async function lockCard(c, userId, cardId) {
    const params = [parseInt(cardId, 10) || 0];
    let sql = 'SELECT * FROM cards WHERE id = $1';
    if (userId) {
        params.push(userId);
        sql += ' AND user_id = $2';
    }
    const card = (await c.query(sql + ' FOR UPDATE', params)).rows[0];
    if (!card || !isCredit(card)) throw notFound('Không tìm thấy thẻ tín dụng');
    return card;
}

/** Sao kê mới nhất của thẻ (null nếu chưa có kỳ nào). */
async function latestStatement(c, cardId, forUpdate = false) {
    const r = await c.query(`SELECT * FROM card_statements WHERE card_id = $1 ORDER BY period_to DESC LIMIT 1${forUpdate ? ' FOR UPDATE' : ''}`, [cardId]);
    return r.rows[0] || null;
}

/**
 * Ghi 1 giao dịch thẻ và cập nhật dư nợ (cards.credit_used). Đây là "sổ cái" riêng của thẻ tín dụng: purchase /
 * interest / fee làm TĂNG dư nợ, payment làm GIẢM. Mỗi dòng ghi cả dư nợ sau giao dịch. Mọi thay đổi dư nợ thẻ đều
 * phải đi qua hàm này.
 */
async function addTx(c, card, kind, amount, { merchant = null, note = null, txId = null } = {}) {
    const delta = kind === 'payment' ? -amount : amount;
    const upd = await c.query('UPDATE cards SET credit_used = credit_used + $1, updated_at = now() WHERE id = $2 RETURNING credit_used', [delta, card.id]);
    card.credit_used = upd.rows[0].credit_used;
    const prefix = { purchase: 'CC', payment: 'CP', interest: 'CI', fee: 'CF' }[kind];
    const r = await c.query(
        `INSERT INTO card_transactions (card_id, code, kind, amount, merchant, note, balance_after, tx_id)
         VALUES ($1,$2,$3,$4,$5,$6,$7,$8) RETURNING *`,
        [card.id, txCode(prefix), kind, amount, merchant, note ? String(note).slice(0, 200) : null, card.credit_used, txId]);
    return r.rows[0];
}

/**
 * Chi tiêu bằng thẻ tín dụng (hiện dùng cho thanh toán hoá đơn và nạp điện thoại). Gọi trong transaction.
 * Chặn khi: thẻ không ở trạng thái hoạt động, đã tắt thanh toán trực tuyến, sao kê gần nhất đang quá hạn, hoặc vượt
 * hạn mức còn lại. Tiền KHÔNG trừ ở tài khoản thanh toán, chỉ tăng dư nợ thẻ.
 */
async function charge(c, userId, cardId, amount, { merchant, note }) {
    const card = await lockCard(c, userId, cardId);
    if (card.status !== 'active') throw forbidden('CARD_LOCKED', 'Thẻ tín dụng đang bị khoá hoặc đã báo mất');
    if (!card.online_pay) throw forbidden('CARD_ONLINE_OFF', 'Thẻ đang tắt thanh toán trực tuyến. Bật lại trong phần cài đặt thẻ.');
    const st = await latestStatement(c, card.id);
    if (st && st.status === 'overdue') {
        throw forbidden('CARD_OVERDUE', `Thẻ đang quá hạn thanh toán. Vui lòng trả tối thiểu ${money(Math.max(0, st.min_due - st.paid))} VND để tiếp tục chi tiêu.`);
    }
    const available = card.credit_limit - card.credit_used;
    if (amount > available) {
        throw bad('CREDIT_LIMIT', `Hạn mức thẻ còn lại ${money(Math.max(0, available))} VND, không đủ cho giao dịch này`, { available: Math.max(0, available) });
    }
    const tx = await addTx(c, card, 'purchase', amount, { merchant, note });
    await notify.add(c, card.user_id, {
        type: 'tx', icon: 'out', title: 'Giao dịch thẻ tín dụng',
        body: `Thẻ •${last4(card)}: −${money(amount)} VND tại ${merchant}. Hạn mức còn lại ${money(card.credit_limit - card.credit_used)} VND.`
    });
    return { tx, card };
}

/**
 * Trả nợ thẻ từ tài khoản thanh toán. Gọi trong transaction. Ghi 2 nơi cùng lúc: sổ cái tài khoản (tiền ra) và sổ thẻ
 * (dư nợ giảm), 2 dòng nối với nhau qua tx_id.
 * Sau đó cập nhật sao kê gần nhất. Trạng thái sao kê: paid = đã trả đủ; overdue = đã quá hạn mà vẫn chưa đủ mức tối
 * thiểu (thẻ còn bị chặn chi tiêu); partial = đã đủ mức tối thiểu nhưng chưa hết; due = chưa trả gì đáng kể và chưa
 * tới hạn.
 * Không cho trả nhiều hơn dư nợ (thẻ không được có số dư dương).
 */
async function repay(c, u, cardId, amount) {
    const card = await lockCard(c, u.id, cardId);
    if (card.credit_used <= 0) throw bad('NO_DEBT', 'Thẻ không có dư nợ cần thanh toán');
    if (amount > card.credit_used) throw bad('OVERPAY', `Dư nợ thẻ hiện tại là ${money(card.credit_used)} VND`, { debt: card.credit_used });
    const acc = await ledger.lock(c, card.account_id);
    if (acc.balance < amount) {
        throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(acc.balance)} VND)`, { balance: acc.balance });
    }
    const tx = await ledger.post(c, acc, {
        code: txCode('CP'), direction: 'out', amount, type: 'card', channel: 'system',
        counterpartyName: 'THẺ TÍN DỤNG •' + last4(card), counterpartyAccount: last4(card),
        note: `Thanh toan du no the tin dung ${last4(card)}`, category: 'Khác'
    });
    const ctx = await addTx(c, card, 'payment', amount, { note: 'Thanh toán dư nợ từ tài khoản', txId: tx.id });
    const st = await latestStatement(c, card.id, true);
    if (st && ['due', 'partial', 'overdue'].includes(st.status)) {
        const paid = st.paid + amount;
        const status = paid >= st.balance ? 'paid' : st.status === 'overdue' && paid < st.min_due ? 'overdue' : st.assessed || paid >= st.min_due ? 'partial' : 'due';
        await c.query('UPDATE card_statements SET paid = $2, status = $3 WHERE id = $1', [st.id, paid, status]);
    }
    await notify.balanceChange(c, u.id, tx);
    return { tx, ctx, card, balance: acc.balance };
}

/**
 * Chốt sao kê cho các thẻ đã qua ngày 25 mà chưa có sao kê của kỳ đó. Trả về số sao kê vừa tạo.
 * Dư nợ sao kê = dư nợ kỳ trước + chi tiêu + lãi / phí − các khoản đã trả, tính trên giao dịch từ sau kỳ trước tới
 * hết ngày chốt. Thẻ không có nợ và không phát sinh gì thì không tạo sao kê.
 * Job chạy mỗi giờ nên có thể chốt muộn vài tiếng, khi đó có khoản trả nợ rơi vào sau ngày chốt nhưng trước lúc tạo
 * sao kê: paidAfter tính các khoản đó là "đã trả cho sao kê này" luôn.
 * Sao kê kỳ cũ còn dở được đóng lại (status closed) vì phần nợ chưa trả của nó đã nằm trong số dư mở đầu của kỳ mới.
 */
async function closeStatements(now = new Date()) {
    const today = vnDay(now);
    const closing = lastClosed(today);
    const cards = await db.query(`SELECT c.id FROM cards c WHERE c.product = 'platinum' AND c.status <> 'closed'
        AND NOT EXISTS (SELECT 1 FROM card_statements s WHERE s.card_id = c.id AND s.period_to = $1)`, [closing]);
    let made = 0;
    for (const row of cards.rows) {
        made += await db.tx(async (c) => {
            const card = await lockCard(c, null, row.id);
            const prev = await latestStatement(c, card.id, true);
            if (prev && prev.period_to >= closing) return 0;
            const after = prev ? endOf(prev.period_to) : new Date(0);
            const sums = (await c.query(
                `SELECT COALESCE(SUM(amount) FILTER (WHERE kind = 'purchase'), 0)::bigint AS spending,
                        COALESCE(SUM(amount) FILTER (WHERE kind = 'payment'), 0)::bigint AS payments,
                        COALESCE(SUM(amount) FILTER (WHERE kind IN ('interest', 'fee')), 0)::bigint AS charges,
                        MIN(created_at) AS first_at
                 FROM card_transactions WHERE card_id = $1 AND created_at > $2 AND created_at <= $3`,
                [card.id, after, endOf(closing)])).rows[0];
            const opening = prev ? prev.balance : 0;
            const balance = Math.max(0, opening + sums.spending + sums.charges - sums.payments);
            if (balance === 0 && sums.spending + sums.charges + sums.payments === 0) return 0;
            const from = prev ? addDays(prev.period_to, 1) : vnDay(sums.first_at || card.created_at);
            const paidAfter = (await c.query(
                `SELECT COALESCE(SUM(amount), 0)::bigint AS n FROM card_transactions WHERE card_id = $1 AND kind = 'payment' AND created_at > $2`,
                [card.id, endOf(closing)])).rows[0].n;
            const due = dueOf(closing);
            const min = minDue(balance);
            await c.query(`UPDATE card_statements SET status = 'closed' WHERE card_id = $1 AND status IN ('due', 'partial', 'overdue')`, [card.id]);
            await c.query(
                `INSERT INTO card_statements (card_id, period_from, period_to, due_date, opening, spending, payments, charges, balance, min_due, paid, status)
                 VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12)`,
                [card.id, from, closing, due, opening, sums.spending, sums.payments, sums.charges, balance, min, Math.min(paidAfter, balance),
                    paidAfter >= balance ? 'paid' : 'due']);
            if (balance > 0) {
                await notify.add(c, card.user_id, {
                    type: 'system', icon: 'bill', title: 'Sao kê thẻ tín dụng',
                    body: `Thẻ •${last4(card)} kỳ ${dmy(from)} – ${dmy(closing)}: dư nợ ${money(balance)} VND, thanh toán tối thiểu ${money(min)} VND, hạn ${dmy(due)}.`
                });
            }
            return 1;
        });
    }
    return made;
}

/**
 * Xử lý sao kê đã qua hạn thanh toán mà chưa trả đủ, mỗi sao kê đúng 1 lần (cờ assessed):
 * - Còn nợ: tính lãi 1 tháng trên phần chưa trả = còn nợ × 28% × 30 / 365.
 * - Chưa trả đủ mức tối thiểu: thêm phí chậm trả 4% phần tối thiểu còn thiếu (ít nhất 50.000đ) và sao kê chuyển sang
 * overdue, thẻ bị chặn chi tiêu cho tới khi trả đủ mức tối thiểu.
 * Lãi và phí được ghi như giao dịch thẻ nên cộng thẳng vào dư nợ.
 */
async function assessOverdue(now = new Date()) {
    const today = vnDay(now);
    const list = await db.query(`SELECT id FROM card_statements WHERE status IN ('due', 'partial') AND NOT assessed AND due_date < $1`, [today]);
    let n = 0;
    for (const row of list.rows) {
        n += await db.tx(async (c) => {
            const s0 = (await c.query('SELECT card_id FROM card_statements WHERE id = $1', [row.id])).rows[0];
            const card = await lockCard(c, null, s0.card_id);
            const st = (await c.query('SELECT * FROM card_statements WHERE id = $1 FOR UPDATE', [row.id])).rows[0];
            if (st.assessed || !['due', 'partial'].includes(st.status)) return 0;
            const remaining = st.balance - st.paid;
            if (remaining <= 0) {
                await c.query(`UPDATE card_statements SET status = 'paid', assessed = true WHERE id = $1`, [st.id]);
                return 0;
            }
            const interest = Math.max(1, Math.round(remaining * APR / 100 * 30 / 365));
            await addTx(c, card, 'interest', interest, { note: `Lãi trên dư nợ sao kê ${dmy(st.period_to)} chưa thanh toán` });
            let fee = 0;
            if (st.paid < st.min_due) {
                fee = Math.max(LATE_FEE_MIN, Math.round((st.min_due - st.paid) * LATE_FEE_RATE));
                await addTx(c, card, 'fee', fee, { note: `Phí chậm thanh toán sao kê ${dmy(st.period_to)}` });
            }
            await c.query('UPDATE card_statements SET status = $2, assessed = true WHERE id = $1', [st.id, fee ? 'overdue' : 'partial']);
            await notify.add(c, card.user_id, {
                type: 'system', icon: 'alert', title: fee ? 'Thẻ tín dụng quá hạn thanh toán' : 'Thẻ tín dụng phát sinh lãi',
                body: fee
                    ? `Thẻ •${last4(card)} chưa thanh toán đủ mức tối thiểu trước ${dmy(st.due_date)}. Đã tính lãi ${money(interest)} VND và phí chậm trả ${money(fee)} VND. Thẻ tạm ngừng chi tiêu đến khi bạn trả đủ ${money(st.min_due - st.paid)} VND.`
                    : `Thẻ •${last4(card)} còn ${money(remaining)} VND dư nợ sao kê chưa trả sau hạn ${dmy(st.due_date)}. Đã tính lãi ${money(interest)} VND.`
            });
            return 1;
        });
    }
    return n;
}

/** Nhắc khách trước hạn thanh toán 3 ngày nếu sao kê còn nợ (mỗi sao kê nhắc 1 lần). */
async function remindDue(now = new Date()) {
    const today = vnDay(now);
    const list = await db.query(
        `UPDATE card_statements s SET reminded = true FROM cards c
         WHERE c.id = s.card_id AND s.status IN ('due', 'partial') AND NOT s.reminded AND NOT s.assessed
           AND s.balance > s.paid AND s.due_date >= $1 AND s.due_date <= $2
         RETURNING s.*, c.user_id, c.number`, [today, addDays(today, REMIND_DAYS)]);
    for (const s of list.rows) {
        await notify.add(db, s.user_id, {
            type: 'system', icon: 'bill', title: 'Sắp đến hạn thanh toán thẻ tín dụng',
            body: `Thẻ •${s.number.slice(12)} còn ${money(s.balance - s.paid)} VND dư nợ sao kê, hạn thanh toán ${dmy(s.due_date)}.`
                + (s.min_due > s.paid ? ` Cần trả tối thiểu ${money(s.min_due - s.paid)} VND để không bị phí chậm trả.` : '')
        });
    }
    return list.rows.length;
}

/** Việc chạy định kỳ: chốt sao kê, nhắc hạn, rồi xử lý sao kê quá hạn. */
async function runCycle(now = new Date()) {
    const statements = await closeStatements(now);
    const reminded = await remindDue(now);
    const overdue = await assessOverdue(now);
    return { statements, reminded, overdue };
}

/**
 * Sao kê trả cho app. remaining = còn phải trả của sao kê, minRemaining = còn thiếu bao nhiêu mới đủ mức tối thiểu.
 */
const statementJson = (s) => s && {
    id: s.id, periodFrom: s.period_from, periodTo: s.period_to, dueDate: s.due_date, opening: s.opening, spending: s.spending,
    payments: s.payments, charges: s.charges, balance: s.balance, minDue: s.min_due, paid: s.paid,
    remaining: Math.max(0, s.balance - s.paid), minRemaining: Math.max(0, s.min_due - s.paid), status: s.status
};

/** Giao dịch thẻ trả cho app. */
const txJson = (t) => ({ id: t.id, code: t.code, kind: t.kind, amount: t.amount, merchant: t.merchant, note: t.note, balanceAfter: t.balance_after, createdAt: t.created_at });

/** Tình hình thẻ tín dụng: dư nợ, sao kê gần nhất, chi tiêu chưa lên sao kê, giao dịch gần đây. */
async function summary(card, client = db) {
    const statements = (await client.query('SELECT * FROM card_statements WHERE card_id = $1 ORDER BY period_to DESC LIMIT 12', [card.id])).rows;
    const latest = statements[0] || null;
    const since = latest ? endOf(latest.period_to) : new Date(0);
    const unbilled = (await client.query(
        `SELECT COALESCE(SUM(amount) FILTER (WHERE kind <> 'payment'), 0)::bigint AS n FROM card_transactions WHERE card_id = $1 AND created_at > $2`,
        [card.id, since])).rows[0].n;
    const txs = (await client.query('SELECT * FROM card_transactions WHERE card_id = $1 ORDER BY id DESC LIMIT 50', [card.id])).rows;
    const today = vnDay();
    return {
        cardId: card.id, last4: last4(card), limit: card.credit_limit, used: card.credit_used,
        available: Math.max(0, card.credit_limit - card.credit_used), unbilled,
        nextClosing: nextClosing(today), nextDue: dueOf(nextClosing(today)),
        apr: APR, minRate: MIN_RATE * 100, closingDay: CLOSING_DAY, dueDay: DUE_DAY,
        statement: statementJson(latest), statements: statements.map(statementJson), transactions: txs.map(txJson)
    };
}

module.exports = { isCredit, charge, repay, closeStatements, remindDue, assessOverdue, runCycle, summary, statementJson, txJson, minDue, vnDay, APR };
