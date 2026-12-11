/** Tham số hệ thống: giá trị mặc định nằm ở đây, giá trị đã đổi (qua phê duyệt) nằm ở bảng params. */
const db = require('../db');

/**
 * Danh mục tham số vận hành: nhãn hiển thị, đơn vị, giá trị mặc định, khoảng cho phép (min – max) và lời giải thích.
 * Thêm tham số mới thì thêm 1 dòng ở đây rồi đọc bằng params.get('khoá') tại nơi dùng; trang Tham số trên web tự hiện
 * thêm.
 * Đổi giá trị không sửa file này mà đi qua web nội bộ: người có quyền đề xuất → người duyệt chấp thuận → ghi vào bảng
 * params.
 */
const DEFS = {
    'approval.supervisor_limit': { label: 'Hạn mức phê duyệt của Kiểm soát viên', unit: 'VND', value: 200000000, min: 10000000, max: 1000000000,
        help: 'Khoản vay, hạn mức thẻ, hoàn tiền vượt mức này phải do Giám đốc chi nhánh duyệt' },
    'alert.large_tx': { label: 'Ngưỡng giao dịch giá trị lớn', unit: 'VND', value: 100000000, min: 10000000, max: 500000000,
        help: 'Một lệnh chuyển đi từ mức này trở lên sẽ sinh cảnh báo' },
    'alert.velocity_count': { label: 'Số lệnh chuyển liên tiếp gây cảnh báo', unit: 'lệnh', value: 5, min: 3, max: 50,
        help: 'Tính trong khoảng thời gian ở tham số bên dưới' },
    'alert.velocity_minutes': { label: 'Khoảng thời gian tính chuyển dồn dập', unit: 'phút', value: 10, min: 1, max: 120, help: '' },
    'alert.structuring_count': { label: 'Số giao dịch sát ngưỡng xác thực khuôn mặt trong 24 giờ', unit: 'giao dịch', value: 3, min: 2, max: 20,
        help: 'Giao dịch 9–10 triệu lặp lại nhiều lần là dấu hiệu chia nhỏ để né xác thực' },
    'alert.new_account_days': { label: 'Tài khoản được coi là mới mở', unit: 'ngày', value: 7, min: 1, max: 90, help: '' },
    'alert.new_account_inflow': { label: 'Tiền vào tài khoản mới mở gây cảnh báo', unit: 'VND', value: 50000000, min: 5000000, max: 500000000,
        help: 'Tổng tiền nhận trong 24 giờ' },
    'loan.late_factor': { label: 'Hệ số lãi phạt quá hạn', unit: 'lần lãi suất trong hạn', value: 1.5, min: 1, max: 1.5,
        help: 'Lãi phạt tính trên gốc của kỳ quá hạn theo số ngày chậm trả; tối đa 150% lãi suất trong hạn' },
    'case.sla_hours': { label: 'Thời hạn xử lý tra soát', unit: 'giờ', value: 72, min: 4, max: 720, help: 'Quá hạn thì phiếu được đánh dấu trễ hạn' }
};

let cache = null;
let cachedAt = 0;

/**
 * Nạp giá trị hiện hành của mọi tham số (mặc định, bị đè bởi giá trị trong bảng params). Giữ trong bộ nhớ 5 giây để
 * các nơi gọi liên tục (quét cảnh báo 20 giây 1 lần, từng lần tính lãi phạt) không phải truy vấn CSDL mỗi lần.
 */
async function load() {
    if (cache && Date.now() - cachedAt < 5000) return cache;
    const rows = (await db.query('SELECT key, value FROM params')).rows;
    const m = {};
    for (const k of Object.keys(DEFS)) m[k] = DEFS[k].value;
    for (const r of rows) if (DEFS[r.key]) m[r.key] = Number(r.value);
    cache = m;
    cachedAt = Date.now();
    return m;
}

/** Đọc nhanh không cần await (dùng trong các hàm tính toán): lấy giá trị đang nhớ, đồng thời tự làm mới ở nền. */
function peek(key) {
    if (!cache || Date.now() - cachedAt >= 5000) load().catch(() => {});
    return cache ? cache[key] : DEFS[key].value;
}

/** Giá trị hiện hành của 1 tham số. */
async function get(key) {
    return (await load())[key];
}

/**
 * Ghi giá trị mới (chỉ gọi từ luồng duyệt, trong transaction của nó) và xoá bộ nhớ đệm để giá trị mới có hiệu lực
 * ngay.
 */
async function set(client, key, value, staffId) {
    await client.query(`INSERT INTO params (key, value, updated_by) VALUES ($1, $2, $3)
        ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by, updated_at = now()`, [key, value, staffId]);
    cache = null;
}

/** Danh sách tham số cho trang Tham số: giá trị hiện hành, giá trị mặc định, ai đổi lần cuối và lúc nào. */
async function list() {
    const m = await load();
    const rows = (await db.query('SELECT p.key, p.updated_at, s.full_name FROM params p LEFT JOIN staff s ON s.id = p.updated_by')).rows;
    const meta = Object.fromEntries(rows.map((r) => [r.key, r]));
    return Object.keys(DEFS).map((k) => ({
        key: k, ...DEFS[k], value: m[k], defaultValue: DEFS[k].value,
        updatedAt: meta[k] ? meta[k].updated_at : null, updatedBy: meta[k] ? meta[k].full_name : null
    }));
}

module.exports = { DEFS, get, peek, set, list };
