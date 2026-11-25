// Gọi API nhân viên: /api/v1/admin/... (token lưu trong sessionStorage, đóng trình duyệt là phải đăng nhập lại)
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

export async function api(path, { method = 'GET', body } = {}) {
    const res = await fetch(BASE + path, {
        method,
        headers: { 'Content-Type': 'application/json', ...(auth.token ? { Authorization: 'Bearer ' + auth.token } : {}) },
        body: body ? JSON.stringify(body) : undefined
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
        if (res.status === 401 && path !== '/auth/login') onExpired();
        const e = json.error || {};
        throw new ApiError(res.status, e.code || 'ERROR', e.message || 'Không kết nối được máy chủ');
    }
    return json;
}

/** Ảnh hồ sơ cần token nên tải về dạng blob rồi hiển thị. */
export async function imageUrl(path) {
    const res = await fetch(BASE + path, { headers: { Authorization: 'Bearer ' + auth.token } });
    if (!res.ok) throw new ApiError(res.status, 'IMAGE', 'Không tải được ảnh');
    return URL.createObjectURL(await res.blob());
}
