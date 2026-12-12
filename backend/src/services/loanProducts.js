/**
 * Danh mục sản phẩm vay: nạp từ bảng loan_products vào calc.PRODUCTS để phần còn lại của server dùng như trước.
 * Danh mục chỉ đổi khi có đề xuất được Giám đốc chi nhánh duyệt (admin/loanProducts.js + admin/approvals.js), nên
 * không cần đọc CSDL mỗi request: giữ trong bộ nhớ, 5 giây làm mới 1 lần, và nạp lại ngay sau khi duyệt.
 */
const db = require('../db');
const calc = require('./loanCalc');

let loadedAt = 0;

/** Đọc bảng loan_products rồi ghi đè vào calc.PRODUCTS. Bảng trống (CSDL chưa khởi tạo) thì giữ 2 sản phẩm mặc định. */
async function reload(client = db) {
    const r = await client.query('SELECT * FROM loan_products ORDER BY (key = \'consumer\') DESC, (key = \'business\') DESC, key');
    loadedAt = Date.now();
    if (!r.rows.length) return;
    for (const k of Object.keys(calc.PRODUCTS)) delete calc.PRODUCTS[k];
    for (const p of r.rows) {
        calc.PRODUCTS[p.key] = { kind: p.kind, name: p.name, rate: Number(p.rate), terms: p.terms, min: p.min_amount, max: p.max_amount, status: p.status };
    }
}

/** Gọi ở đầu các API cần danh mục mới nhất (danh sách sản phẩm, nộp hồ sơ). Lỗi CSDL thì dùng tạm bản đang nhớ. */
async function ensure() {
    if (Date.now() - loadedAt < 5000) return;
    try {
        await reload();
    } catch (e) {
        console.error('[loanProducts] không nạp được danh mục sản phẩm vay: ' + e.message);
    }
}

/** Sản phẩm đang nhận hồ sơ, dạng trả cho app. */
const active = () => Object.entries(calc.PRODUCTS).filter(([, p]) => p.status === 'active')
    .map(([key, p]) => ({ key, kind: p.kind, name: p.name, rate: p.rate, terms: p.terms, min: p.min, max: p.max }));

module.exports = { reload, ensure, active };
