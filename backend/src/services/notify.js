const { money } = require('../utils/format');

/** Thêm thông báo (dùng chung client của transaction nếu có). */
function add(client, userId, { type, title, body, icon = 'info', txId = null }) {
    return client.query(
        `INSERT INTO notifications (user_id, type, title, body, icon, tx_id) VALUES ($1, $2, $3, $4, $5, $6)`,
        [userId, type, title, body, icon, txId]);
}

/** "Biến động số dư" sau mỗi giao dịch. */
function balanceChange(client, userId, tx) {
    const sign = tx.direction === 'in' ? '+' : '−';
    const who = tx.counterparty_name ? (tx.direction === 'in' ? ` từ ${tx.counterparty_name}` : ` đến ${tx.counterparty_name}`) : '';
    const body = `${sign}${money(tx.amount)} VND${who}. Số dư: ${money(tx.balance_after)} VND.`
        + (tx.note ? ` ND: ${tx.note}` : '');
    return add(client, userId, {
        type: 'tx', title: 'Biến động số dư', body: body.slice(0, 300),
        icon: tx.direction === 'in' ? 'in' : 'out', txId: tx.id
    });
}

module.exports = { add, balanceChange };
