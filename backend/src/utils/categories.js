// Phân loại giao dịch theo từ khoá trong nội dung. Người dùng sửa lại được ở màn chi tiết.
const RULES = [
    ['Ăn uống', ['tra sua', 'cafe', 'ca phe', 'an trua', 'an sang', 'an toi', 'com', 'bun', 'pho', 'banh', 'nha hang', 'highlands', 'phuc long']],
    ['Mua sắm', ['shopee', 'lazada', 'tiki', 'sieu thi', 'cua hang', 'mua', 'quan ao']],
    ['Di chuyển', ['grab', 'be ', 'xang', 'taxi', 'xe bus', 'gui xe']],
    ['Hoá đơn', ['tien dien', 'tien nuoc', 'internet', 'wifi', 'hoa don', 'cuoc']],
    ['Nạp ĐT', ['nap dt', 'nap the', 'nap tien dien thoai']]
];

/** Bỏ dấu + viết thường để so từ khoá: "Trà Sữa" → "tra sua". */
function plain(s) {
    return String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '')
        .replace(/đ/g, 'd').replace(/Đ/g, 'D').toLowerCase();
}

/** Danh mục cho giao dịch chuyển tiền dựa trên nội dung. */
function forTransfer(note, direction) {
    const s = plain(note) + ' ';
    if (direction === 'in') return s.includes('luong') || s.includes('thuong') ? 'Thu nhập' : 'Chuyển tiền';
    for (const [cat, words] of RULES) {
        if (words.some((w) => s.includes(w))) return cat;
    }
    return 'Chuyển tiền';
}

const ALL = ['Chuyển tiền', 'Ăn uống', 'Mua sắm', 'Hoá đơn', 'Nạp ĐT', 'Di chuyển', 'Thu nhập', 'Tiết kiệm', 'Khác'];

module.exports = { forTransfer, ALL };
