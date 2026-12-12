/**
 * Tính lịch trả nợ (giống công thức trong app):
 *  - declining: dư nợ giảm dần, gốc chia đều, lãi tính trên dư nợ còn lại
 *  - equal: trả đều, mỗi kỳ cùng một số tiền (gốc + lãi)
 * Ngày trả: ngày 15 hằng tháng, kỳ đầu là ngày 15 của tháng sau ngày giải ngân.
 */
const PAY_DAY = 15;

// Danh mục sản phẩm vay đang dùng. 2 dòng dưới là giá trị ban đầu; khi server chạy, services/loanProducts.js nạp
// danh mục từ bảng loan_products đè lên object này (giữ nguyên object để mọi nơi đang đọc PRODUCTS thấy ngay bản mới).
const PRODUCTS = {
    consumer: { kind: 'consumer', name: 'Vay tiêu dùng tín chấp', rate: 12, terms: [6, 12, 24, 36], min: 10000000, max: 300000000, status: 'active' },
    business: { kind: 'business', name: 'Vay vốn kinh doanh', rate: 10.5, terms: [12, 24, 36, 60], min: 10000000, max: 1000000000, status: 'active' }
};
const UNSECURED_MAX = 300000000;   // vay kinh doanh không tài sản đảm bảo tối đa 300 triệu
const SAVINGS_DISCOUNT = 1.5;      // thế chấp sổ tiết kiệm giảm 1,5%/năm

/** Ngày (YYYY-MM-DD) kỳ đầu: 15 tháng sau, theo giờ Việt Nam. */
function firstDue(from = new Date()) {
    const vn = new Date(from.getTime() + 7 * 3600 * 1000);
    let y = vn.getUTCFullYear();
    let m = vn.getUTCMonth() + 2; // tháng sau (1-12)
    if (m > 12) {
        m -= 12;
        y += 1;
    }
    return `${y}-${String(m).padStart(2, '0')}-${String(PAY_DAY).padStart(2, '0')}`;
}

/**
 * Cộng k tháng vào ngày 'YYYY-MM-DD', giữ nguyên ngày trong tháng (ngày trả nợ luôn là 15 nên tháng nào cũng có).
 */
function addMonths(isoDate, k) {
    const [y, m, d] = isoDate.split('-').map(Number);
    const t = (m - 1) + k;
    const yy = y + Math.floor(t / 12);
    const mm = (t % 12) + 1;
    return `${yy}-${String(mm).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

/**
 * Lập lịch trả nợ: mảng các kỳ {index, dueDate, principal, interest, total}. r là lãi suất 1 tháng.
 * - declining (dư nợ giảm dần): gốc mỗi kỳ = tiền vay / số tháng; lãi kỳ nào tính trên dư nợ còn lại của kỳ đó nên
 * giảm dần.
 * - equal (trả đều): tổng mỗi kỳ là pmt = P × r / (1 − (1 + r)^(−n)); gốc của kỳ = pmt − lãi của kỳ, nên gốc tăng
 * dần.
 * Mọi con số làm tròn tới đồng. Kỳ cuối không tính theo công thức mà trả đúng phần gốc còn lại (amount − tổng gốc đã
 * xếp), để tổng gốc các kỳ luôn bằng đúng số tiền vay, không thừa thiếu vài đồng do làm tròn.
 * first = null (lúc hồ sơ chưa giải ngân) thì các kỳ chưa có ngày đến hạn.
 * Công thức phải giữ giống Loans.schedule() bên app, vì app dùng nó để cho khách xem trước.
 */
function schedule(amount, months, ratePerYear, method, first) {
    const r = ratePerYear / 100 / 12;
    const equal = method === 'equal';
    const pmt = equal ? amount * r / (1 - Math.pow(1 + r, -months)) : 0;
    const principalEach = amount / months;
    let balance = amount;
    let paidPrincipal = 0;
    const rows = [];
    for (let k = 1; k <= months; k++) {
        const interest = Math.round(balance * r);
        let principal = equal ? Math.round(pmt - balance * r) : Math.round(principalEach);
        if (k === months) principal = amount - paidPrincipal; // kỳ cuối trả nốt phần làm tròn
        paidPrincipal += principal;
        balance -= principal;
        rows.push({ index: k, dueDate: first ? addMonths(first, k - 1) : null, principal, interest, total: principal + interest });
    }
    return rows;
}

module.exports = { PRODUCTS, UNSECURED_MAX, SAVINGS_DISCOUNT, PAY_DAY, firstDue, addMonths, schedule };
