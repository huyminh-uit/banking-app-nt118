export const money = (n) => (Number(n) || 0).toLocaleString('vi-VN');
export const vnd = (n) => money(n) + ' ₫';

export function dateTime(iso) {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' });
}

export function date(iso) {
    if (!iso) return '—';
    if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) return iso.split('-').reverse().join('/');
    return new Date(iso).toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' });
}

export function ago(iso) {
    const s = Math.floor((Date.now() - new Date(iso).getTime()) / 1000);
    if (s < 60) return 'vừa xong';
    if (s < 3600) return Math.floor(s / 60) + ' phút trước';
    if (s < 86400) return Math.floor(s / 3600) + ' giờ trước';
    return Math.floor(s / 86400) + ' ngày trước';
}

export const EKYC = { none: 'Chưa xác thực', pending: 'Chờ duyệt', verified: 'Đã xác thực', rejected: 'Bị từ chối', approved: 'Đã duyệt' };
export const LOAN = { pending: 'Chờ duyệt', active: 'Đang vay', closed: 'Đã tất toán', rejected: 'Từ chối', cancelled: 'Khách huỷ' };
export const CARD = { active: 'Hoạt động', locked: 'Đang khoá', lost: 'Báo mất', closed: 'Đã đóng' };
export const TX_TYPE = { transfer: 'Chuyển khoản', bill: 'Hoá đơn', topup: 'Nạp ĐT', savings: 'Tiết kiệm', bonus: 'Quà tặng',
    deposit: 'Nộp tiền', loan: 'Khoản vay', wallet: 'Ví điện tử' };
export const ACTIONS = {
    LOGIN: 'Đăng nhập', CHANGE_PASSWORD: 'Đổi mật khẩu', LOCK_CUSTOMER: 'Khoá khách hàng', UNLOCK_CUSTOMER: 'Mở khoá khách hàng',
    APPROVE_EKYC: 'Duyệt eKYC', REJECT_EKYC: 'Từ chối eKYC', APPROVE_LOAN: 'Duyệt + giải ngân vay', REJECT_LOAN: 'Từ chối vay',
    APPROVE_CREDIT: 'Duyệt thẻ tín dụng', REJECT_CREDIT: 'Từ chối thẻ tín dụng', LOCK_CARD: 'Khoá thẻ', UNLOCK_CARD: 'Mở khoá thẻ',
    CLOSE_CHAT: 'Đóng hội thoại', BROADCAST: 'Gửi thông báo', CREATE_STAFF: 'Tạo nhân viên', UPDATE_STAFF: 'Sửa nhân viên'
};
