// Quyền của nhân viên đang đăng nhập (máy chủ vẫn kiểm tra lại ở từng API; ở đây chỉ để ẩn/hiện menu và nút bấm)
let perms = [];

export function setPermissions(list) {
    perms = list || [];
}

export function can(...need) {
    return need.some((p) => perms.includes(p));
}
