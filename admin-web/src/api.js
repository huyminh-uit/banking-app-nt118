/**
 * Mọi lần web nội bộ gọi server đều đi qua file này (/api/v1/admin/...), các trang không tự gọi fetch.
 * Token phiên làm việc chỉ nằm trong sessionStorage: đóng tab là mất, không lưu lâu dài trên máy, vì máy ở quầy giao
 * dịch có thể nhiều người dùng chung.
 */
const BASE = '/api/v1/admin';
const KEY = 'bapp_admin_token';

/**
 * Đọc / ghi token. Bọc try-catch vì vài trình duyệt ở chế độ riêng tư chặn sessionStorage; khi đó coi như chưa đăng
 * nhập chứ không để trang trắng.
 */
export const auth = {
    get token() {
        try { return sessionStorage.getItem(KEY); } catch (e) { return null; }
    },
    set(t) {
        try { t ? sessionStorage.setItem(KEY, t) : sessionStorage.removeItem(KEY); } catch (e) { /* trình duyệt chặn lưu */ }
    }
};

/** Lỗi server trả về: status HTTP, mã lỗi để rẽ nhánh, và message tiếng Việt để hiện thẳng cho người dùng. */
export class ApiError extends Error {
    constructor(status, code, message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}

/**
 * Hàm App đăng ký để được gọi khi phiên hết hạn (server trả 401): App sẽ xoá token và đưa về màn đăng nhập kèm lý do.
 * Nhờ vậy từng trang không phải tự xử lý trường hợp hết phiên.
 */
let onExpired = () => {};
export function setOnExpired(fn) { onExpired = fn; }

/** Header chung, có kèm token nếu đã đăng nhập. */
function headers(extra) {
    return { ...(auth.token ? { Authorization: 'Bearer ' + auth.token } : {}), ...extra };
}

/**
 * Gọi 1 API JSON. Thành công trả về dữ liệu, thất bại ném ApiError.
 * Lỗi 401 ở API bất kỳ (trừ nhóm /auth/ của màn đăng nhập) nghĩa là phiên đã kết thúc → báo cho App qua onExpired.
 * background: true cho các request trang tự gửi định kỳ (đếm việc chờ, hỏi tin nhắn mới). Server không tính chúng là
 * "có thao tác", nên phiên vẫn tự hết hạn khi người dùng rời máy.
 */
export async function api(path, { method = 'GET', body, background = false } = {}) {
    const res = await fetch(BASE + path, {
        method,
        headers: headers({ 'Content-Type': 'application/json', ...(background ? { 'X-Background': '1' } : {}) }),
        body: body ? JSON.stringify(body) : undefined
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
        const e = json.error || {};
        if (res.status === 401 && !path.startsWith('/auth/')) onExpired(e.message);
        throw new ApiError(res.status, e.code || 'ERROR', e.message || 'Không kết nối được máy chủ');
    }
    return json;
}

/** Ảnh hồ sơ cần token nên tải về dạng blob rồi hiển thị. */
export async function imageUrl(path) {
    const res = await fetch(BASE + path, { headers: headers() });
    if (!res.ok) throw new ApiError(res.status, 'IMAGE', 'Không tải được ảnh');
    return URL.createObjectURL(await res.blob());
}

/** Tải file xuất (CSV) về máy. */
export async function download(path, filename) {
    const res = await fetch(BASE + path, { headers: headers() });
    if (!res.ok) {
        const j = await res.json().catch(() => ({}));
        throw new ApiError(res.status, 'DOWNLOAD', (j.error && j.error.message) || 'Không tải được file');
    }
    const url = URL.createObjectURL(await res.blob());
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}
