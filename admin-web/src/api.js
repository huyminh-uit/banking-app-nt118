// Gọi API nhân viên: /api/v1/admin/... Token chỉ nằm trong sessionStorage (đóng tab là hết), không lưu lâu dài trên máy.
const BASE = '/api/v1/admin';
const KEY = 'bapp_admin_token';

export const auth = {
    get token() {
        try { return sessionStorage.getItem(KEY); } catch (e) { return null; }
    },
    set(t) {
        try { t ? sessionStorage.setItem(KEY, t) : sessionStorage.removeItem(KEY); } catch (e) { /* trình duyệt chặn lưu */ }
    }
};

export class ApiError extends Error {
    constructor(status, code, message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}

let onExpired = () => {};
export function setOnExpired(fn) { onExpired = fn; }

function headers(extra) {
    return { ...(auth.token ? { Authorization: 'Bearer ' + auth.token } : {}), ...extra };
}

/**
 * background: true cho các request trang tự gửi định kỳ (đếm việc chờ, hỏi tin nhắn mới) —
 * máy chủ không tính chúng là "có thao tác" nên phiên vẫn tự hết hạn khi người dùng rời máy.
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
