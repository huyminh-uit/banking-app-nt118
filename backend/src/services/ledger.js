const { txCode } = require('../utils/format');
const { bad } = require('../utils/errors');

/** Khoá dòng tài khoản để cập nhật số dư (tránh 2 giao dịch cùng lúc làm sai số dư). */
async function lock(client, accountId) {
    const r = await client.query('SELECT * FROM accounts WHERE id = $1 FOR UPDATE', [accountId]);
    return r.rows[0];
}

/**
 * Ghi 1 dòng sổ cái và cập nhật số dư. Tài khoản phải được lock() trước trong cùng transaction.
 * Trả về dòng giao dịch vừa tạo.
 */
async function post(client, account, e) {
    const delta = e.direction === 'in' ? e.amount : -e.amount;
    if (e.direction === 'out' && account.balance < e.amount) {
        throw bad('INSUFFICIENT_BALANCE', 'Số dư không đủ để thực hiện giao dịch', { balance: account.balance });
    }
    const upd = await client.query('UPDATE accounts SET balance = balance + $1 WHERE id = $2 RETURNING balance',
        [delta, account.id]);
    account.balance = upd.rows[0].balance;

    const r = await client.query(
        `INSERT INTO transactions (code, account_id, direction, amount, balance_after, type, channel,
            counterparty_name, counterparty_account, counterparty_bank, note, category, face_verified,
            transfer_ref, idempotency_key)
         VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15) RETURNING *`,
        [e.code || txCode(), account.id, e.direction, e.amount, account.balance, e.type, e.channel || 'internal',
            e.counterpartyName || null, e.counterpartyAccount || null, e.counterpartyBank || null,
            e.note || '', e.category || 'Khác', !!e.faceVerified, e.transferRef || null, e.idempotencyKey || null]);
    return r.rows[0];
}

/** Đổi dòng DB sang JSON trả cho app. */
function toJson(t) {
    return {
        id: t.id,
        code: t.code,
        direction: t.direction,
        amount: t.amount,
        fee: t.fee,
        balanceAfter: t.balance_after,
        type: t.type,
        channel: t.channel,
        counterpartyName: t.counterparty_name,
        counterpartyAccount: t.counterparty_account,
        counterpartyBank: t.counterparty_bank,
        note: t.note,
        category: t.category,
        categoryByUser: t.category_by_user,
        faceVerified: t.face_verified,
        status: t.status,
        createdAt: t.created_at
    };
}

/** Tổng tiền đã chuyển đi trong ngày (tính hạn mức). */
async function usedToday(client, accountId, since) {
    const r = await client.query(
        `SELECT COALESCE(SUM(amount), 0) AS used FROM transactions
         WHERE account_id = $1 AND direction = 'out' AND type = 'transfer' AND created_at >= $2`,
        [accountId, since]);
    return r.rows[0].used;
}

module.exports = { lock, post, toJson, usedToday };
