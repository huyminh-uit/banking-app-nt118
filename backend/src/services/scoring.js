/**
 * Chấm điểm hồ sơ vay theo thẻ điểm 100 điểm (hỗ trợ chuyên viên thẩm định, không tự quyết định thay người).
 * Thông tin CIC là GIẢ LẬP: đồ án không được kết nối Trung tâm Thông tin tín dụng quốc gia.
 */
const crypto = require('crypto');

const GROUPS = ['', 'Nợ đủ tiêu chuẩn', 'Nợ cần chú ý', 'Nợ dưới tiêu chuẩn', 'Nợ nghi ngờ', 'Nợ có khả năng mất vốn'];

/** Phân nhóm nợ theo số ngày quá hạn. */
function debtGroup(overdueDays) {
    if (overdueDays < 10) return 1;
    if (overdueDays <= 90) return 2;
    if (overdueDays <= 180) return 3;
    if (overdueDays <= 360) return 4;
    return 5;
}

/** Nhóm nợ tại tổ chức tín dụng khác (giả lập, cố định theo số CCCD để mỗi khách luôn ra cùng 1 kết quả). */
function simulatedCic(idNumber) {
    const n = parseInt(crypto.createHash('sha256').update('cic:' + (idNumber || '')).digest('hex').slice(0, 6), 16) % 100;
    const group = n < 90 ? 1 : n < 98 ? 2 : 3;
    return { group, groupName: GROUPS[group], simulated: true };
}

/**
 * Chấm điểm 1 hồ sơ vay trên thang 100, gồm 6 tiêu chí (điểm tối đa trong ngoặc): tỷ lệ trả nợ / thu nhập DTI (35),
 * thời gian là khách hàng (15), tiền gửi so với khoản vay (15), lịch sử trả nợ tại ngân hàng (15), nhóm nợ CIC giả
 * lập (10), tài sản đảm bảo (10).
 * Xếp hạng: A từ 80, B từ 65, C từ 50, D từ 35, còn lại E. Có 2 điều kiện loại trực tiếp đè lên điểm số: nợ xấu CIC
 * từ nhóm 3 → hạng E; đang quá hạn tại ngân hàng → tối đa hạng D.
 * Trả về tổng điểm, hạng, câu khuyến nghị và bảng điểm từng tiêu chí (factors) để nhân viên thấy vì sao ra điểm đó.
 * Kết quả chỉ để tham khảo: duyệt hay từ chối vẫn do người quyết định.
 * f: { income, monthlyPayment, otherMonthly, accountAgeDays, liquid, amount, closedLoans, overdueNow, collateral,
 * idNumber }
 */
function score(f) {
    const factors = [];
    const add = (name, value, points, max) => factors.push({ name, value, points, max });

    const dti = f.income > 0 ? (f.monthlyPayment + f.otherMonthly) / f.income : null;
    add('Tỷ lệ trả nợ / thu nhập (DTI)', dti === null ? 'Không khai thu nhập' : (dti * 100).toFixed(1) + '%',
        dti === null ? 0 : dti <= 0.3 ? 35 : dti <= 0.4 ? 28 : dti <= 0.5 ? 18 : dti <= 0.6 ? 8 : 0, 35);

    const age = f.accountAgeDays;
    add('Thời gian quan hệ với ngân hàng', age + ' ngày', age >= 365 ? 15 : age >= 180 ? 12 : age >= 90 ? 9 : age >= 30 ? 6 : 3, 15);

    const ratio = f.amount > 0 ? f.liquid / f.amount : 0;
    add('Số dư tiền gửi so với khoản vay', (ratio * 100).toFixed(1) + '%', ratio >= 0.5 ? 15 : ratio >= 0.2 ? 11 : ratio >= 0.05 ? 7 : 3, 15);

    add('Lịch sử trả nợ tại ngân hàng', f.overdueNow ? 'Đang có kỳ quá hạn' : f.closedLoans > 0 ? `Đã tất toán ${f.closedLoans} khoản` : 'Chưa có lịch sử',
        f.overdueNow ? 0 : f.closedLoans > 0 ? 15 : 10, 15);

    const cic = simulatedCic(f.idNumber);
    add('Nhóm nợ CIC (giả lập)', `Nhóm ${cic.group} – ${cic.groupName}`, cic.group === 1 ? 10 : cic.group === 2 ? 3 : 0, 10);

    add('Tài sản đảm bảo', f.collateral || 'Không (tín chấp)', !f.collateral ? 4 : /tiết kiệm/i.test(f.collateral) ? 10 : 8, 10);

    const total = factors.reduce((s, x) => s + x.points, 0);
    let grade = total >= 80 ? 'A' : total >= 65 ? 'B' : total >= 50 ? 'C' : total >= 35 ? 'D' : 'E';
    let recommendation = { A: 'Đề xuất duyệt', B: 'Đề xuất duyệt', C: 'Cân nhắc, nên bổ sung chứng từ thu nhập', D: 'Hạn chế cho vay', E: 'Đề xuất từ chối' }[grade];
    // Điều kiện loại trực tiếp
    if (cic.group >= 3) {
        grade = 'E';
        recommendation = 'Đề xuất từ chối: có nợ xấu (nhóm 3 trở lên) tại tổ chức tín dụng khác';
    } else if (f.overdueNow) {
        grade = grade < 'D' ? 'D' : grade;
        recommendation = 'Hạn chế cho vay: đang có kỳ trả nợ quá hạn tại ngân hàng';
    }
    return { total, grade, recommendation, dti: dti === null ? null : Number(dti.toFixed(3)), cic, factors };
}

module.exports = { score, debtGroup, simulatedCic, GROUPS };
