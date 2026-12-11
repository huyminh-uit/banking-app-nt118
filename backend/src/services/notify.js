/**
 * Tạo thông báo cho khách hàng. Mỗi thông báo là 1 dòng trong bảng notifications và được dùng cho 3 việc: hiện ở màn
 * Thông báo của app, làm nguồn cho BalanceWatcher (app đang mở hỏi tin mới mỗi vài giây), và được services/push.js
 * đẩy qua Firebase khi app đã tắt.
 * type: tx (biến động số dư) | promo (ưu đãi) | system (bảo mật, hồ sơ, nhắc hạn).
 */
const { money } = require('../utils/format');

/**
 * Thêm 1 thông báo. client là client của transaction đang chạy (để thông báo chỉ tồn tại khi giao dịch COMMIT), hoặc
 * truyền db nếu không ở trong transaction.
 */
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
