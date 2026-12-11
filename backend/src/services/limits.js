/**
 * Hạn mức giao dịch mỗi ngày, tính CHUNG cho chuyển khoản, nạp ví, hoá đơn, nạp điện thoại. "Ngày" tính theo giờ Việt
 * Nam (0 giờ là reset).
 * Không có bảng đếm riêng: số đã dùng hôm nay được cộng trực tiếp từ sổ giao dịch mỗi lần kiểm tra, nên không bao giờ
 * lệch với thực tế.
 */
const { money, startOfTodayVN } = require('../utils/format');
const { bad } = require('../utils/errors');

const UNVERIFIED_DAILY = 5000000;    // chưa xác thực CCCD: 5 triệu / ngày

// Giao dịch tính vào hạn mức ngày: tiền đi ra khỏi ngân hàng (chuyển khoản, nạp ví, hoá đơn, nạp điện thoại).
// Gửi tiết kiệm, trả nợ vay, trả nợ thẻ không tính vì tiền vẫn nằm ở ngân hàng; khoản hệ thống tự trích (kênh auto) cũng không tính.
const COUNTED = ['transfer', 'wallet', 'bill', 'topup'];

/**
 * Hạn mức đang thực sự áp dụng: tài khoản đã eKYC dùng mức tự đặt (daily_limit); chưa eKYC thì bị chặn trần 5 triệu
 * dù có đặt cao hơn.
 */
function effectiveDaily(u) {
    return u.ekyc_status === 'verified' ? u.daily_limit : Math.min(u.daily_limit, UNVERIFIED_DAILY);
}

/** Tổng tiền đã dùng trong ngày của tài khoản (tính hạn mức). */
async function usedToday(client, accountId, since = startOfTodayVN()) {
    const r = await client.query(
        `SELECT COALESCE(SUM(amount), 0) AS used FROM transactions
         WHERE account_id = $1 AND direction = 'out' AND type = ANY($3) AND channel <> 'auto' AND created_at >= $2`,
        [accountId, since, COUNTED]);
    return r.rows[0].used;
}

/**
 * Chặn giao dịch nếu cộng thêm amount sẽ vượt hạn mức ngày (mã lỗi E61).
 * Phải gọi trong transaction, SAU khi đã ledger.lock() tài khoản. Nếu kiểm tra trước khi khoá, 2 giao dịch song song
 * cùng thấy "còn hạn mức" rồi cùng đi qua.
 */
async function check(client, u, accountId, amount) {
    const daily = effectiveDaily(u);
    const used = await usedToday(client, accountId);
    if (used + amount > daily) {
        const msg = u.ekyc_status === 'verified'
            ? `Bạn đã dùng ${money(used)} / ${money(daily)} VND hạn mức hôm nay. Có thể tăng hạn mức ở Cá nhân → Hạn mức chuyển tiền.`
            : `Tài khoản chưa xác thực CCCD nên chỉ giao dịch tối đa ${money(daily)} VND/ngày (đã dùng ${money(used)} VND).`;
        throw bad('E61', msg, { usedToday: used, daily });
    }
}

module.exports = { UNVERIFIED_DAILY, COUNTED, effectiveDaily, usedToday, check };
