// Quyền của nhân viên đang đăng nhập (máy chủ vẫn kiểm tra lại ở từng API; ở đây chỉ để ẩn/hiện menu và nút bấm)
let perms = [];

/** App gọi sau khi đăng nhập (và xoá khi đăng xuất). */
export function setPermissions(list) {
    perms = list || [];
}

/**
 * Có ít nhất 1 trong các quyền liệt kê không. Dùng để ẩn menu / nút: {can('cards.lock') && <Button>Khoá
 * thẻ</Button>}.
 */
export function can(...need) {
    return need.some((p) => perms.includes(p));
}
