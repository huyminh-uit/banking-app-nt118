/**
 * Sổ cái: NƠI DUY NHẤT được phép thay đổi số dư tài khoản. Mọi chức năng đụng tới tiền (chuyển khoản, hoá đơn, tiết
 * kiệm, vay, ví, hoàn tiền...) đều phải đi qua post(), không tự UPDATE accounts.
 * Nguyên tắc: số dư không bao giờ đổi mà thiếu 1 dòng trong bảng transactions giải thích vì sao. Mỗi dòng ghi cả số
 * dư sau giao dịch (balance_after), nên cộng dồn các dòng của 1 tài khoản luôn phải ra đúng số dư hiện tại; bộ kiểm
 * thử có kiểm tra điều này.
 * Cách dùng chuẩn, luôn nằm trong db.tx():
 *   const acc = await ledger.lock(c, accountId);   // khoá dòng tài khoản
 *   ... kiểm tra hạn mức, điều kiện ...
 *   const t = await ledger.post(c, acc, { direction: 'out', amount, type: 'bill', ... });
 */
const { txCode } = require('../utils/format');
const { bad } = require('../utils/errors');

/**
 * Khoá dòng tài khoản bằng SELECT ... FOR UPDATE và trả về dòng đó. Transaction khác muốn đụng vào tài khoản này phải
 * đợi tới khi mình COMMIT / ROLLBACK.
 * Không khoá thì 2 lệnh chuyển gần như cùng lúc sẽ cùng đọc số dư 100k, cùng thấy "đủ tiền" và cùng trừ 80k → tài
 * khoản bị âm.
 * Giao dịch đụng 2 tài khoản thì phải khoá theo thứ tự id tăng dần (xem routes/transfers.js), không thì 2 người
 * chuyển chéo cho nhau có thể khoá chết lẫn nhau.
 */
async function lock(client, accountId) {
    const r = await client.query('SELECT * FROM accounts WHERE id = $1 FOR UPDATE', [accountId]);
    return r.rows[0];
}

/**
 * Ghi 1 dòng sổ cái và cập nhật số dư. account phải là dòng vừa lấy từ lock() trong cùng transaction.
 * Kiểm tra đủ tiền nằm ngay ở đây, nên không chức năng nào làm âm tài khoản được dù quên tự kiểm tra. Số dư mới lấy
 * từ chính câu UPDATE ... RETURNING và gán lại vào account, nên gọi post() nhiều lần liên tiếp trên cùng 1 account
 * vẫn đúng.
 * e gồm: direction (in / out), amount, type (transfer, bill, topup, savings, loan, wallet...), channel, thông tin đối
 * ứng, note, category, idempotencyKey. Trả về dòng giao dịch vừa tạo.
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

/** Tổng tiền đã dùng trong ngày (tính hạn mức) — xem services/limits.js. */
function usedToday(client, accountId, since) {
    return require('./limits').usedToday(client, accountId, since);
}

module.exports = { lock, post, toJson, usedToday };
