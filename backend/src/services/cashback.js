/**
 * Hoàn tiền theo chương trình ưu đãi. Gọi ngay sau khi khách thanh toán xong (hoá đơn, nạp điện thoại), trong cùng
 * transaction với lần thanh toán đó.
 * Tiền hoàn là tiền của ngân hàng chi cho khuyến mãi: mỗi chương trình có 1 ngân sách (budget) do kiểm soát viên
 * duyệt lúc phát hành, mỗi lần hoàn cộng vào spent. Chi hết ngân sách thì chương trình tự kết thúc, không ai hoàn tay
 * được và cũng không hoàn vượt được số đã duyệt.
 * Tiền vào tài khoản khách vẫn đi qua sổ cái (ledger.post) như mọi khoản khác, loại giao dịch là cashback.
 */
const ledger = require('./ledger');
const notify = require('./notify');
const { txCode, money } = require('../utils/format');

/** Chương trình áp dụng cho loại thanh toán nào. */
const APPLY = { bill: 'Mọi hoá đơn', electric: 'Hoá đơn điện', water: 'Hoá đơn nước', internet: 'Cước Internet',
    tv: 'Cước truyền hình', topup: 'Nạp tiền điện thoại' };

/** Ngày hôm nay theo giờ Việt Nam (YYYY-MM-DD). */
const todayVN = () => new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);

/**
 * Tìm chương trình đang chạy khớp với lần thanh toán này và hoàn tiền cho khách. Trả về { amount, code, title,
 * transaction } hoặc null nếu không có chương trình nào áp dụng được.
 * kinds: các giá trị apply_to được tính, ví dụ trả tiền điện là ['bill', 'electric'], nạp điện thoại là ['topup'].
 * acc: dòng tài khoản đã khoá sẵn (nếu lần thanh toán trừ từ tài khoản); trả bằng thẻ tín dụng thì để null, hàm tự
 * khoá.
 * Khoá dòng chương trình (FOR UPDATE) để 2 khách thanh toán cùng lúc không cùng ăn phần ngân sách cuối.
 * Lỗi ở phần hoàn tiền không được làm hỏng lần thanh toán của khách, nên bọc trong SAVEPOINT: lỗi thì bỏ riêng phần
 * hoàn, thanh toán vẫn thành công.
 */
async function reward(c, userId, { kinds, amount, sourceRef, acc = null }) {
    await c.query('SAVEPOINT cashback');
    try {
        const today = todayVN();
        const list = await c.query(
            `SELECT * FROM promotions WHERE status = 'active' AND starts_on <= $1 AND ends_on >= $1 AND apply_to = ANY($2)
             AND spent < budget ORDER BY percent DESC, id FOR UPDATE`, [today, kinds]);
        for (const p of list.rows) {
            const used = (await c.query('SELECT COUNT(*)::int AS n FROM promotion_rewards WHERE promotion_id = $1 AND user_id = $2',
                [p.id, userId])).rows[0].n;
            if (used >= p.per_customer) continue;
            const back = Math.min(Math.floor(amount * Number(p.percent) / 100), p.max_per_tx, p.budget - p.spent);
            if (back < 1) continue;

            const account = acc || await ledger.lock(c, (await c.query('SELECT id FROM accounts WHERE user_id = $1', [userId])).rows[0].id);
            const tx = await ledger.post(c, account, {
                code: txCode('CB'), direction: 'in', amount: back, type: 'cashback', channel: 'system',
                counterpartyName: 'BANKING APP - UU DAI', note: `Hoan tien uu dai ${p.code} cho GD ${sourceRef}`, category: 'Thu nhập'
            });
            await c.query(`INSERT INTO promotion_rewards (promotion_id, user_id, amount, base_amount, source_ref, tx_id) VALUES ($1,$2,$3,$4,$5,$6)`,
                [p.id, userId, back, amount, sourceRef, tx.id]);
            // chi hết ngân sách thì chương trình tự kết thúc (gỡ khỏi app), ended_by để trống vì không ai bấm
            const spent = p.spent + back;
            await c.query(`UPDATE promotions SET spent = $2${spent >= p.budget ? ", status = 'ended', ended_at = now()" : ''} WHERE id = $1`, [p.id, spent]);
            await notify.add(c, userId, {
                type: 'promo', icon: 'gift', txId: tx.id, title: `Bạn được hoàn ${money(back)} VND`,
                body: `Ưu đãi "${p.title}": hoàn ${money(back)} VND vào tài khoản cho giao dịch ${sourceRef}.`
            });
            await c.query('RELEASE SAVEPOINT cashback');
            return { amount: back, code: p.code, title: p.title, transaction: tx };
        }
        await c.query('RELEASE SAVEPOINT cashback');
        return null;
    } catch (e) {
        await c.query('ROLLBACK TO SAVEPOINT cashback');
        console.error('[cashback] không hoàn được cho GD ' + sourceRef + ': ' + e.message);
        return null;
    }
}

module.exports = { APPLY, reward };
