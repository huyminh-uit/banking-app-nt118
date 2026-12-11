/**
 * Điều hướng bằng phần # của địa chỉ (ví dụ /admin#/customers/12) thay vì dùng thư viện router: nhẹ, không cần cấu
 * hình server, F5 không bị lỗi 404.
 */
export function go(path) {
    window.location.hash = '#/' + path;
}
