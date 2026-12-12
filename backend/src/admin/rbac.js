/**
 * Phân quyền theo chức danh. Mỗi chức danh chỉ có đúng các quyền cần cho phần việc của mình
 * (nguyên tắc đặc quyền tối thiểu); người lập yêu cầu và người duyệt luôn là 2 chức danh khác nhau.
 */
const { forbidden } = require('../utils/errors');

const ROLES = {
    admin: 'Quản trị hệ thống',
    cskh: 'Giao dịch viên / CSKH',
    credit: 'Chuyên viên thẩm định tín dụng',
    card: 'Chuyên viên thẻ',
    supervisor: 'Kiểm soát viên',
    director: 'Giám đốc chi nhánh',
    compliance: 'Kiểm soát tuân thủ'
};

/**
 * Bảng quyền của từng chức danh. Tên quyền dạng "<nhóm>.<việc>". Vài quy ước:
 * - "x.request" / "x.propose": chỉ được LẬP yêu cầu, phải có người khác duyệt mới thành.
 * - "approvals.own": được có hàng "yêu cầu của tôi"; "approvals.decide": được duyệt yêu cầu của người khác.
 * - Không chức danh nào vừa lập vừa duyệt cùng 1 loại việc: chuyên viên (cskh, credit, card, compliance) lập, kiểm
 * soát viên / giám đốc duyệt.
 * Sửa bảng này là đổi quyền ngay cho cả API (hàm can) lẫn giao diện (web ẩn hiện menu theo danh sách quyền trả về lúc
 * đăng nhập).
 */
const PERMISSIONS = {
    // Quản trị hệ thống chỉ quản lý tài khoản nhân viên, không tham gia nghiệp vụ
    admin: ['staff.manage', 'logins.view', 'audit.view', 'params.view'],
    cskh: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'customers.unlock.request',
        'ekyc.review', 'cards.view', 'cards.lock', 'tx.view', 'chat.handle', 'cases.handle', 'refund.request',
        'broadcast.request', 'promotions.view', 'promotions.request', 'approvals.own'],
    credit: ['customers.view', 'customers.reveal', 'customers.note', 'loans.view', 'loans.appraise', 'tx.view', 'promotions.view', 'promotions.request',
        'approvals.own'],
    card: ['customers.view', 'customers.note', 'cards.view', 'cards.lock', 'cards.unlock', 'credit.appraise', 'tx.view', 'promotions.view',
        'promotions.request', 'approvals.own'],
    supervisor: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'ekyc.review', 'loans.view', 'cards.view',
        'cards.unlock', 'tx.view', 'chat.handle', 'cases.handle', 'alerts.view', 'approvals.decide', 'reports.view',
        'params.view', 'params.propose', 'promotions.view', 'promotions.end', 'assistant.view', 'loanproducts.propose'],
    director: ['customers.view', 'customers.reveal', 'loans.view', 'cards.view', 'tx.view', 'alerts.view', 'approvals.decide',
        'reports.view', 'params.view', 'audit.view', 'promotions.view', 'promotions.end', 'assistant.view'],
    compliance: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'customers.unlock.request', 'loans.view',
        'cards.view', 'cards.lock', 'tx.view', 'alerts.view', 'alerts.handle', 'reports.view', 'params.view', 'params.propose',
        'audit.view', 'logins.view', 'assistant.view', 'approvals.own']
};

/** Danh sách quyền của 1 chức danh, chức danh lạ thì không có quyền nào. */
function permissionsOf(role) {
    return PERMISSIONS[role] || [];
}

/** Nhân viên này có quyền perm không. Dùng trong thân hàm khi cần rẽ nhánh theo quyền. */
function has(staff, perm) {
    return permissionsOf(staff.role).includes(perm);
}

/**
 * Middleware gắn vào route: cần ít nhất 1 trong các quyền liệt kê, không thì trả 403 kèm tên chức danh. Ví dụ:
 * router.post('/x', can('cards.lock'), wrap(...)).
 */
function can(...perms) {
    return (req, res, next) => {
        if (perms.some((p) => has(req.staff, p))) return next();
        next(forbidden('NO_PERMISSION', `Chức danh ${ROLES[req.staff.role] || req.staff.role} không có quyền thực hiện thao tác này`));
    };
}

module.exports = { ROLES, PERMISSIONS, permissionsOf, has, can };
