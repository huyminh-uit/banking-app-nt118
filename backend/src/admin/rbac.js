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

const PERMISSIONS = {
    // Quản trị hệ thống chỉ quản lý tài khoản nhân viên, không tham gia nghiệp vụ
    admin: ['staff.manage', 'logins.view', 'audit.view', 'params.view'],
    cskh: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'customers.unlock.request',
        'ekyc.review', 'cards.view', 'cards.lock', 'tx.view', 'chat.handle', 'cases.handle', 'refund.request',
        'broadcast.request', 'approvals.own'],
    credit: ['customers.view', 'customers.reveal', 'customers.note', 'loans.view', 'loans.appraise', 'tx.view', 'approvals.own'],
    card: ['customers.view', 'customers.note', 'cards.view', 'cards.lock', 'cards.unlock', 'credit.appraise', 'tx.view', 'approvals.own'],
    supervisor: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'ekyc.review', 'loans.view', 'cards.view',
        'cards.unlock', 'tx.view', 'chat.handle', 'cases.handle', 'alerts.view', 'approvals.decide', 'reports.view',
        'params.view', 'params.propose'],
    director: ['customers.view', 'customers.reveal', 'loans.view', 'cards.view', 'tx.view', 'alerts.view', 'approvals.decide',
        'reports.view', 'params.view', 'audit.view'],
    compliance: ['customers.view', 'customers.reveal', 'customers.note', 'customers.lock', 'customers.unlock.request', 'loans.view',
        'cards.view', 'cards.lock', 'tx.view', 'alerts.view', 'alerts.handle', 'reports.view', 'params.view', 'params.propose',
        'audit.view', 'logins.view', 'approvals.own']
};

function permissionsOf(role) {
    return PERMISSIONS[role] || [];
}

function has(staff, perm) {
    return permissionsOf(staff.role).includes(perm);
}

/** Middleware: cần ít nhất 1 trong các quyền. */
function can(...perms) {
    return (req, res, next) => {
        if (perms.some((p) => has(req.staff, p))) return next();
        next(forbidden('NO_PERMISSION', `Chức danh ${ROLES[req.staff.role] || req.staff.role} không có quyền thực hiện thao tác này`));
    };
}

module.exports = { ROLES, PERMISSIONS, permissionsOf, has, can };
