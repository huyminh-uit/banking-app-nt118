/**
 * Định dạng hiển thị (tiền, ngày giờ theo giờ Việt Nam) và các bảng đổi mã trạng thái của server sang chữ tiếng Việt.
 * Server chỉ trả mã (pending, active...), chữ hiển thị nằm cả ở đây để sửa câu chữ 1 chỗ.
 */
export const money = (n) => (Number(n) || 0).toLocaleString('vi-VN');
/** 1250000 → "1.250.000 ₫". */
export const vnd = (n) => money(n) + ' ₫';

/** Ngày giờ đầy đủ theo giờ Việt Nam, không có giá trị thì hiện dấu gạch. */
export function dateTime(iso) {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' });
}

/**
 * Chỉ ngày. Chuỗi dạng 'YYYY-MM-DD' (cột DATE của CSDL) được đảo thẳng thành dd/mm/yyyy, không đi qua Date để khỏi bị
 * lệch ngày do múi giờ.
 */
export function date(iso) {
    if (!iso) return '—';
    if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) return iso.split('-').reverse().join('/');
    return new Date(iso).toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' });
}

/** Thời gian tương đối: "5 phút trước", "2 giờ trước". */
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

/** Hôm nay theo giờ Việt Nam, dạng YYYY-MM-DD (cho ô chọn ngày). */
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
    deposit: 'Nộp tiền', loan: 'Khoản vay', wallet: 'Ví điện tử', refund: 'Hoàn tiền', cashback: 'Hoàn tiền ưu đãi' };
/** Loại thanh toán được hoàn tiền theo chương trình ưu đãi. */
export const APPLY_TO = { bill: 'mọi hoá đơn', electric: 'hoá đơn điện', water: 'hoá đơn nước', internet: 'cước Internet', tv: 'cước truyền hình',
    topup: 'nạp tiền điện thoại' };
export const LOGIN_RESULT = { ok: 'Thành công', wrong_password: 'Sai mật khẩu', wrong_totp: 'Sai mã 2 bước', locked: 'Đang bị khoá',
    inactive: 'Tài khoản vô hiệu', unknown_user: 'Không có tài khoản' };

/**
 * Tên hiển thị của các loại thao tác trong nhật ký kiểm toán. Backend ghi mã (LOCK_CARD...), thêm mã mới ở backend
 * thì thêm 1 dòng ở đây, không thì nhật ký hiện nguyên mã.
 */
export const ACTIONS = {
    LOGIN: 'Đăng nhập', LOGOUT: 'Đăng xuất', CHANGE_PASSWORD: 'Đổi mật khẩu', ENABLE_2FA: 'Bật xác thực 2 bước', STAFF_LOCKED: 'Khoá do nhập sai',
    LOCK_CUSTOMER: 'Khoá tài khoản khách', REVEAL_PII: 'Xem dữ liệu cá nhân đầy đủ', ADD_NOTE: 'Ghi chú khách hàng',
    APPROVE_EKYC: 'Duyệt eKYC', REJECT_EKYC: 'Từ chối eKYC', LOCK_CARD: 'Khoá thẻ', UNLOCK_CARD: 'Mở khoá thẻ', CLOSE_CHAT: 'Đóng hội thoại',
    REQUEST_LOAN_DECISION: 'Lập tờ trình vay', APPROVE_LOAN_DECISION: 'Chấp thuận tờ trình vay', DECLINE_LOAN_DECISION: 'Trả lại tờ trình vay',
    REQUEST_CREDIT_DECISION: 'Lập tờ trình thẻ', APPROVE_CREDIT_DECISION: 'Chấp thuận tờ trình thẻ', DECLINE_CREDIT_DECISION: 'Trả lại tờ trình thẻ',
    REQUEST_CUSTOMER_UNLOCK: 'Đề nghị mở khoá', APPROVE_CUSTOMER_UNLOCK: 'Duyệt mở khoá', DECLINE_CUSTOMER_UNLOCK: 'Không duyệt mở khoá',
    REQUEST_REFUND: 'Đề nghị hoàn tiền', APPROVE_REFUND: 'Duyệt hoàn tiền', DECLINE_REFUND: 'Không duyệt hoàn tiền',
    REQUEST_BROADCAST: 'Đề nghị gửi thông báo', APPROVE_BROADCAST: 'Duyệt gửi thông báo', DECLINE_BROADCAST: 'Không duyệt thông báo',
    REQUEST_LOAN_PRODUCT: 'Đề xuất sản phẩm vay', APPROVE_LOAN_PRODUCT: 'Duyệt sản phẩm vay', DECLINE_LOAN_PRODUCT: 'Không duyệt sản phẩm vay',
    REQUEST_PARAM_CHANGE: 'Đề nghị đổi tham số', APPROVE_PARAM_CHANGE: 'Duyệt đổi tham số', DECLINE_PARAM_CHANGE: 'Không duyệt đổi tham số',
    CANCEL_REQUEST: 'Rút yêu cầu', ASSIGN_CASE: 'Nhận phiếu tra soát', RESOLVE_CASE: 'Đóng phiếu tra soát', REJECT_CASE: 'Từ chối khiếu nại',
    CONFIRM_ALERT: 'Xác nhận cảnh báo', CLEAR_ALERT: 'Bỏ qua cảnh báo', RUN_RECONCILIATION: 'Chạy đối soát', EXPORT_TRANSACTIONS: 'Xuất sao kê',
    EXPORT_REPORT: 'Xuất báo cáo', EXPORT_AUDIT: 'Xuất nhật ký', CREATE_STAFF: 'Tạo nhân viên', UPDATE_STAFF: 'Sửa nhân viên',
    RESET_STAFF_PASSWORD: 'Cấp lại mật khẩu', RESET_STAFF_2FA: 'Đặt lại xác thực 2 bước',
    VIEW_DOCUMENT: 'Xem giấy tờ hồ sơ', VIEW_ASSISTANT_CHAT: 'Xem hội thoại Trợ lý AI', REQUEST_PROMOTION: 'Đề nghị phát hành ưu đãi', APPROVE_PROMOTION: 'Duyệt phát hành ưu đãi',
    DECLINE_PROMOTION: 'Không duyệt ưu đãi', END_PROMOTION: 'Kết thúc sớm ưu đãi'
};

export const STATEMENT = { due: 'Chờ thanh toán', partial: 'Trả một phần', paid: 'Đã thanh toán', overdue: 'Quá hạn', closed: 'Đã chuyển kỳ sau' };
export const CARD_TX = { purchase: 'Chi tiêu', payment: 'Trả nợ', interest: 'Lãi', fee: 'Phí chậm trả' };
/** Dung lượng file dễ đọc: "350 KB", "1,2 MB". */
export const fileSize = (n) => (n >= 1048576 ? (n / 1048576).toFixed(1).replace('.', ',') + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB');
