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

/** Còn bao lâu tới hạn (phiếu tra soát). */
export function remaining(iso) {
    const s = Math.floor((new Date(iso).getTime() - Date.now()) / 1000);
    const abs = Math.abs(s);
    const text = abs < 3600 ? Math.floor(abs / 60) + ' phút' : abs < 86400 ? Math.floor(abs / 3600) + ' giờ' : Math.floor(abs / 86400) + ' ngày';
    return s >= 0 ? 'còn ' + text : 'trễ ' + text;
}

export function todayVN() {
    return new Date(Date.now() + 7 * 3600 * 1000).toISOString().slice(0, 10);
}

export const EKYC = { none: 'Chưa xác thực', pending: 'Chờ duyệt', verified: 'Đã xác thực', rejected: 'Bị từ chối', approved: 'Đã duyệt' };
export const LOAN = { pending: 'Chờ quyết định', active: 'Đang vay', closed: 'Đã tất toán', rejected: 'Từ chối', cancelled: 'Khách huỷ' };
export const CARD = { active: 'Hoạt động', locked: 'Đang khoá', lost: 'Báo mất', closed: 'Đã đóng' };
export const APPROVAL = { pending: 'Chờ duyệt', approved: 'Đã chấp thuận', rejected: 'Không chấp thuận', cancelled: 'Đã rút' };
export const CASE = { open: 'Mới tiếp nhận', processing: 'Đang xử lý', resolved: 'Đã giải quyết', rejected: 'Từ chối khiếu nại' };
export const ALERT = { open: 'Chờ xem xét', cleared: 'Hợp lệ', confirmed: 'Xác nhận rủi ro' };
export const SEVERITY = { high: 'Cao', medium: 'Trung bình', low: 'Thấp' };
export const TX_TYPE = { transfer: 'Chuyển khoản', bill: 'Hoá đơn', topup: 'Nạp ĐT', savings: 'Tiết kiệm', bonus: 'Quà tặng',
    deposit: 'Nộp tiền', loan: 'Khoản vay', wallet: 'Ví điện tử', refund: 'Hoàn tiền' };
export const LOGIN_RESULT = { ok: 'Thành công', wrong_password: 'Sai mật khẩu', wrong_totp: 'Sai mã 2 bước', locked: 'Đang bị khoá',
    inactive: 'Tài khoản vô hiệu', unknown_user: 'Không có tài khoản' };

export const ACTIONS = {
    LOGIN: 'Đăng nhập', LOGOUT: 'Đăng xuất', CHANGE_PASSWORD: 'Đổi mật khẩu', ENABLE_2FA: 'Bật xác thực 2 bước', STAFF_LOCKED: 'Khoá do nhập sai',
    LOCK_CUSTOMER: 'Khoá tài khoản khách', REVEAL_PII: 'Xem dữ liệu cá nhân đầy đủ', ADD_NOTE: 'Ghi chú khách hàng',
    APPROVE_EKYC: 'Duyệt eKYC', REJECT_EKYC: 'Từ chối eKYC', LOCK_CARD: 'Khoá thẻ', UNLOCK_CARD: 'Mở khoá thẻ', CLOSE_CHAT: 'Đóng hội thoại',
    REQUEST_LOAN_DECISION: 'Lập tờ trình vay', APPROVE_LOAN_DECISION: 'Chấp thuận tờ trình vay', DECLINE_LOAN_DECISION: 'Trả lại tờ trình vay',
    REQUEST_CREDIT_DECISION: 'Lập tờ trình thẻ', APPROVE_CREDIT_DECISION: 'Chấp thuận tờ trình thẻ', DECLINE_CREDIT_DECISION: 'Trả lại tờ trình thẻ',
    REQUEST_CUSTOMER_UNLOCK: 'Đề nghị mở khoá', APPROVE_CUSTOMER_UNLOCK: 'Duyệt mở khoá', DECLINE_CUSTOMER_UNLOCK: 'Không duyệt mở khoá',
    REQUEST_REFUND: 'Đề nghị hoàn tiền', APPROVE_REFUND: 'Duyệt hoàn tiền', DECLINE_REFUND: 'Không duyệt hoàn tiền',
    REQUEST_BROADCAST: 'Đề nghị gửi thông báo', APPROVE_BROADCAST: 'Duyệt gửi thông báo', DECLINE_BROADCAST: 'Không duyệt thông báo',
    REQUEST_PARAM_CHANGE: 'Đề nghị đổi tham số', APPROVE_PARAM_CHANGE: 'Duyệt đổi tham số', DECLINE_PARAM_CHANGE: 'Không duyệt đổi tham số',
    CANCEL_REQUEST: 'Rút yêu cầu', ASSIGN_CASE: 'Nhận phiếu tra soát', RESOLVE_CASE: 'Đóng phiếu tra soát', REJECT_CASE: 'Từ chối khiếu nại',
    CONFIRM_ALERT: 'Xác nhận cảnh báo', CLEAR_ALERT: 'Bỏ qua cảnh báo', RUN_RECONCILIATION: 'Chạy đối soát', EXPORT_TRANSACTIONS: 'Xuất sao kê',
    EXPORT_REPORT: 'Xuất báo cáo', EXPORT_AUDIT: 'Xuất nhật ký', CREATE_STAFF: 'Tạo nhân viên', UPDATE_STAFF: 'Sửa nhân viên',
    RESET_STAFF_PASSWORD: 'Cấp lại mật khẩu', RESET_STAFF_2FA: 'Đặt lại xác thực 2 bước'
};
