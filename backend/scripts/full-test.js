// Kiểm tra các chức năng cuối kỳ: thẻ, vay, ví, eKYC gửi ảnh + duyệt, khuôn mặt, chat, thông báo đẩy và hệ thống vận hành nội bộ
// (đăng nhập 2 bước, phân quyền theo chức danh, duyệt 2 lớp, tra soát, cảnh báo giao dịch, báo cáo, nhật ký chuỗi băm).
// CHỈ chạy trên CSDL thử nghiệm ở máy mình: script xoá sạch tài khoản nhân viên để dựng lại từ đầu.
// Chạy trên CSDL vừa seed: node db/seed.js --reset && node scripts/full-test.js
// Ảnh khuôn mặt để test (không kèm trong repo): đặt TESTDATA=thư mục chứa face_a.jpg, face_a2.jpg (cùng người), face_b.jpg (người khác).
require('dotenv').config();
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const bcrypt = require('bcryptjs');
const { Pool } = require('pg');
const sec = require('../src/admin/security');

const PORT = 3998;
const BASE = `http://127.0.0.1:${PORT}/api/v1`;
const TESTDATA = process.env.TESTDATA || path.join(__dirname, '../../tc/testdata');
const HAS_FACES = ['face_a.jpg', 'face_a2.jpg', 'face_b.jpg'].every((f) => fs.existsSync(path.join(TESTDATA, f)));
let logs = '';
let passed = 0;

function assert(cond, msg, extra) {
    if (!cond) throw new Error('FAIL: ' + msg + (extra ? ' → ' + JSON.stringify(extra).slice(0, 400) : ''));
    passed++;
    console.log('  ✓ ' + msg);
}

async function call(method, url, body, token) {
    const res = await fetch(BASE + url, {
        method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
        body: body ? JSON.stringify(body) : undefined
    });
    const json = await res.json().catch(() => ({}));
    return { status: res.status, body: json };
}

async function upload(url, fields, files, token) {
    const fd = new FormData();
    for (const [k, val] of Object.entries(fields)) fd.append(k, val);
    for (const [k, file] of Object.entries(files)) fd.append(k, new Blob([fs.readFileSync(file)], { type: 'image/jpeg' }), path.basename(file));
    const res = await fetch(BASE + url, { method: 'POST', headers: token ? { Authorization: 'Bearer ' + token } : {}, body: fd });
    return { status: res.status, body: await res.json().catch(() => ({})) };
}

async function lastOtp(email) {
    for (let i = 0; i < 30; i++) {
        const re = new RegExp(`to=${email.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}[\\s\\S]*?(\\d{6})`, 'g');
        let m, code = null;
        while ((m = re.exec(logs))) code = m[1];
        if (code) return code;
        await new Promise((r) => setTimeout(r, 100));
    }
    throw new Error('Không thấy OTP trong log');
}

const pinOf = async (token, pin = '135790') => (await call('POST', '/me/pin/verify', { pin }, token)).body.pinToken;
const balanceOf = async (token) => (await call('GET', '/home', null, token)).body.account.balance;

const pool = new Pool({ connectionString: process.env.DATABASE_URL });
const secrets = {};     // khoá TOTP của từng nhân viên (lấy lúc bật xác thực 2 bước)
const lastStep = {};

/** Dựng lại tài khoản quản trị ban đầu như trên máy chủ mới cài. */
async function resetStaff() {
    if (process.env.NODE_ENV === 'production' || !/localhost|127\.0\.0\.1/.test(process.env.DATABASE_URL || '')) {
        throw new Error('full-test chỉ chạy trên CSDL thử nghiệm ở localhost');
    }
    await pool.query('TRUNCATE staff, system_state, params RESTART IDENTITY CASCADE');
    await pool.query(`INSERT INTO staff (username, full_name, role, password_hash) VALUES ('admin', 'Quản trị hệ thống', 'admin', $1)`,
        [await bcrypt.hash('Admin@2026', 4)]);
}

/** Mã TOTP chưa dùng của nhân viên (mỗi mã chỉ dùng được 1 lần nên lần đăng nhập kế tiếp lấy mã của bước sau). */
async function totpCode(username) {
    let step = Math.max(sec.currentStep(), (lastStep[username] || 0) + 1);
    while (step > sec.currentStep() + 1) await new Promise((r) => setTimeout(r, 1000));
    lastStep[username] = step;
    return sec.totpAt(secrets[username], step);
}

/** Đăng nhập đủ các bước: mật khẩu → (đổi mật khẩu lần đầu) → (bật xác thực 2 bước) → mã 6 số. Trả về token. */
async function staffLogin(username, password, newPassword) {
    let r = await call('POST', '/admin/auth/login', { username, password });
    if (r.status !== 200) throw new Error(`Đăng nhập ${username} lỗi: ${JSON.stringify(r.body)}`);
    let { ticket, next } = r.body;
    if (next === 'password') {
        r = await call('POST', '/admin/auth/password', { ticket, newPassword });
        ({ ticket, next } = r.body);
    }
    if (next === 'enroll') secrets[username] = (await call('POST', '/admin/auth/totp/setup', { ticket })).body.secret;
    r = await call('POST', '/admin/auth/totp', { ticket, code: await totpCode(username) });
    if (r.status !== 200) throw new Error(`Mã 2 bước của ${username} lỗi: ${JSON.stringify(r.body)}`);
    return r.body.token;
}

/** Tìm yêu cầu chờ duyệt theo mã rồi quyết định. */
async function decide(code, token, approve = true, note) {
    const list = await call('GET', '/admin/approvals', null, token);
    const a = (list.body.items || []).find((x) => x.code === code);
    if (!a) return { status: 404, body: list.body };
    return call('POST', `/admin/approvals/${a.id}/${approve ? 'approve' : 'reject'}`, { note }, token);
}

async function main() {
    await resetStaff();
    const server = spawn(process.execPath, [path.join(__dirname, '..', 'src', 'server.js')], {
        env: { ...process.env, PORT, SMTP_HOST: '', SMTP_USER: '', NODE_ENV: 'test' }
    });
    server.stdout.on('data', (d) => { logs += d.toString(); });
    server.stderr.on('data', (d) => { logs += d.toString(); });
    await new Promise((r) => setTimeout(r, 1500));

    try {
        const login = async (phone) => (await call('POST', '/auth/login', { phone, password: 'Bank@2026', deviceName: 'Test' })).body;
        const minh = await login('0901234567');
        const duy = await login('0987654321');
        const nhi = await login('0912345678');
        assert(minh.accessToken && duy.accessToken && nhi.accessToken, 'Đăng nhập 3 tài khoản mẫu');

        console.log('Web admin – bảo mật đăng nhập nhân viên');
        let r = await call('POST', '/admin/auth/login', { username: 'admin', password: 'sai' });
        assert(r.status === 401, 'Sai mật khẩu nhân viên bị từ chối');
        r = await call('POST', '/admin/auth/login', { username: 'admin', password: 'Admin@2026' });
        assert(r.status === 200 && r.body.next === 'password' && r.body.reason === 'first_login' && !r.body.token, 'Lần đầu đăng nhập: bắt đổi mật khẩu, chưa cấp phiên');
        let ticket = r.body.ticket;
        r = await call('POST', '/admin/auth/password', { ticket, newPassword: 'matkhau1' });
        assert(r.status === 400 && r.body.error.code === 'WEAK_PASSWORD', 'Mật khẩu yếu bị từ chối');
        r = await call('POST', '/admin/auth/password', { ticket, newPassword: 'Admin@2026' });
        assert(r.status === 400 && r.body.error.code === 'WEAK_PASSWORD', 'Mật khẩu chứa tên đăng nhập bị từ chối');
        r = await call('POST', '/admin/auth/password', { ticket, newPassword: 'Quantri#2026x' });
        assert(r.status === 200 && r.body.next === 'enroll', 'Đổi mật khẩu xong: bắt bật xác thực 2 bước');
        ticket = r.body.ticket;
        r = await call('POST', '/admin/auth/totp', { ticket, code: '123456' });
        assert(r.status === 400 && r.body.error.code === 'TOTP_NOT_SET', 'Chưa quét mã thì chưa nhập được mã 6 số');
        r = await call('POST', '/admin/auth/totp/setup', { ticket });
        assert(r.status === 200 && /^[A-Z2-7]{32}$/.test(r.body.secret) && r.body.otpauthUrl.startsWith('otpauth://totp/'), 'Cấp khoá xác thực 2 bước (quét bằng Authenticator)');
        secrets.admin = r.body.secret;
        const wrongCode = String((Number(sec.totpAt(secrets.admin, sec.currentStep())) + 1) % 1000000).padStart(6, '0');
        r = await call('POST', '/admin/auth/totp', { ticket, code: wrongCode });
        assert(r.status === 401 && r.body.error.code === 'WRONG_TOTP', 'Mã 6 số sai bị từ chối');
        const goodCode = await totpCode('admin');
        r = await call('POST', '/admin/auth/totp', { ticket, code: goodCode });
        assert(r.status === 200 && r.body.token && r.body.staff.role === 'admin' && r.body.permissions.includes('staff.manage') && r.body.idleMinutes === 15,
            'Đủ 3 bước mới được cấp phiên làm việc');
        const adminT = r.body.token;
        r = await call('POST', '/admin/auth/login', { username: 'admin', password: 'Quantri#2026x' });
        assert(r.body.next === 'totp', 'Lần sau: mật khẩu → mã 6 số');
        r = await call('POST', '/admin/auth/totp', { ticket: r.body.ticket, code: goodCode });
        assert(r.status === 401, 'Mã 6 số đã dùng không dùng lại được');
        r = await call('GET', '/admin/dashboard', null, minh.accessToken);
        assert(r.status === 401, 'Token khách hàng không vào được API nhân viên');
        r = await call('GET', '/admin/dashboard', null, adminT);
        assert(r.status === 200 && r.body.system && !r.body.customers, 'Quản trị hệ thống chỉ thấy số liệu hệ thống');
        r = await call('GET', '/admin/customers', null, adminT);
        assert(r.status === 403 && r.body.error.code === 'NO_PERMISSION', 'Quản trị hệ thống không xem được dữ liệu khách hàng');

        console.log('Web admin – tài khoản theo chức danh');
        const T = {};
        const people = { cskh: 'Nguyễn Thị Lan', credit: 'Trần Quốc Bảo', card: 'Lê Thu Hà', supervisor: 'Phạm Minh Tuấn', director: 'Đỗ Hoàng Nam', compliance: 'Vũ Thị Mai' };
        for (const [role, fullName] of Object.entries(people)) {
            r = await call('POST', '/admin/staff', { username: 'nv.' + role, fullName, role }, adminT);
            if (r.status !== 201) assert(false, 'Tạo nhân viên ' + role, r.body);
            T[role] = await staffLogin('nv.' + role, r.body.tempPassword, `Nv#${role}2026xy`);
        }
        assert(Object.keys(T).length === 6, 'Tạo 6 nhân viên, mỗi người tự đổi mật khẩu tạm và bật xác thực 2 bước');
        r = await call('POST', '/admin/staff', { username: 'nv.x', fullName: 'Người Thử', role: 'giamdoc' }, adminT);
        assert(r.status === 400, 'Chức danh không hợp lệ bị từ chối');
        r = await call('GET', '/admin/staff', null, T.cskh);
        assert(r.status === 403, 'Giao dịch viên không quản lý được nhân viên');
        const oldCskh = T.cskh;
        T.cskh = await staffLogin('nv.cskh', 'Nv#cskh2026xy');
        r = await call('GET', '/admin/me', null, oldCskh);
        assert(r.status === 401 && r.body.error.code === 'SESSION_ENDED', 'Đăng nhập nơi khác thì phiên cũ kết thúc (mỗi người 1 phiên)');
        r = await call('GET', '/admin/dashboard', null, T.supervisor);
        assert(r.status === 200 && r.body.customers.total >= 3 && r.body.last7Days.length === 7 && r.body.todo.approvals === 0, 'Kiểm soát viên xem tổng quan nghiệp vụ');
        await call('POST', '/admin/alerts/scan', {}, T.compliance);   // đặt mốc bắt đầu giám sát giao dịch

        console.log('Thẻ');
        r = await call('GET', '/cards', null, minh.accessToken);
        assert(r.status === 200 && r.body.cards.length === 1 && r.body.cards[0].product === 'napas', 'Tự có thẻ ghi nợ nội địa');
        const napas = r.body.cards[0];
        assert(/^9704 •••• •••• \d{4}$/.test(napas.numberMasked), 'Số thẻ được che');
        r = await call('POST', '/cards', { product: 'visa', physical: false }, minh.accessToken);
        assert(r.status === 403 && r.body.error.code === 'PIN_REQUIRED', 'Mở thẻ cần mã PIN');
        r = await call('POST', '/cards', { product: 'visa', physical: false, pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 201 && r.body.card.product === 'visa', 'Mở thẻ Visa');
        const visa = r.body.card;
        r = await call('POST', '/cards', { product: 'visa', pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 409, 'Không mở trùng loại thẻ');
        r = await call('POST', '/cards', { product: 'platinum', pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'CREDIT_NEEDS_APPROVAL', 'Thẻ tín dụng phải qua xét duyệt');
        r = await call('POST', `/cards/${visa.id}/reveal`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        const digits = r.body.number.replace(/ /g, '');
        const luhn = digits.split('').reverse().reduce((s, d, i) => { let n = +d; if (i % 2) { n *= 2; if (n > 9) n -= 9; } return s + n; }, 0) % 10 === 0;
        assert(r.status === 200 && digits.length === 16 && luhn && /^\d{3}$/.test(r.body.cvv), 'Xem đủ số thẻ (đúng chuẩn Luhn) + CVV');
        r = await call('PATCH', `/cards/${visa.id}`, { online: false }, minh.accessToken);
        assert(r.body.card.online === false, 'Tắt thanh toán online');
        r = await call('POST', `/cards/${visa.id}/lock`, {}, minh.accessToken);
        assert(r.body.card.status === 'locked', 'Khoá thẻ');
        r = await call('POST', `/cards/${visa.id}/unlock`, {}, minh.accessToken);
        assert(r.status === 403, 'Mở khoá cần PIN');
        r = await call('POST', `/cards/${visa.id}/unlock`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.body.card.status === 'active', 'Mở khoá thẻ');
        r = await call('PUT', `/cards/${visa.id}/pin`, { cardPin: '123456', pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'WEAK_PIN', 'Chặn PIN thẻ yếu');
        r = await call('PUT', `/cards/${visa.id}/pin`, { cardPin: '2847', pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 200, 'Đặt PIN thẻ');
        r = await call('POST', `/cards/${napas.id}/report-lost`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.body.card.status === 'lost', 'Báo mất thẻ');
        r = await call('POST', `/cards/${napas.id}/unlock`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 403 && r.body.error.code === 'CARD_LOST', 'Thẻ báo mất không mở lại được');
        r = await call('POST', `/cards/${napas.id}/reissue`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 201 && r.body.card.last4 !== napas.last4, 'Cấp lại thẻ mới (số mới)');
        r = await call('GET', `/cards/${visa.id}/reveal`, null, duy.accessToken);
        r = await call('POST', `/cards/${visa.id}/reveal`, { pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 404, 'Không xem được thẻ của người khác');

        console.log('Thẻ tín dụng (nhân viên duyệt)');
        r = await call('POST', '/cards/credit-applications', { income: 3000000, requestedLimit: 10000000 }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'INCOME_TOO_LOW', 'Thu nhập dưới 5 triệu bị từ chối');
        r = await call('POST', '/cards/credit-applications', { income: 15000000, requestedLimit: 30000000, job: 'Sinh viên làm thêm' }, minh.accessToken);
        assert(r.status === 201 && r.body.application.status === 'pending', 'Nộp hồ sơ thẻ tín dụng');
        r = await call('POST', '/cards/credit-applications', { income: 15000000, requestedLimit: 30000000 }, minh.accessToken);
        assert(r.status === 409, 'Không nộp trùng hồ sơ');
        r = await call('GET', '/admin/credit-applications', null, T.card);
        const app = r.body.items.find((x) => x.requestedLimit === 30000000);
        assert(app && app.phone.includes('*'), 'Chuyên viên thẻ thấy hồ sơ, số điện thoại đã che');
        r = await call('POST', `/admin/credit-applications/${app.id}/appraise`, { decision: 'approve', limit: 20000000, note: 'Thu nhập ổn định, đề xuất 20 triệu' }, T.cskh);
        assert(r.status === 403, 'Giao dịch viên không được thẩm định thẻ');
        r = await call('POST', `/admin/credit-applications/${app.id}/appraise`, { decision: 'approve', limit: 90000000, note: 'Thu nhập ổn định, đề xuất 90 triệu' }, T.card);
        assert(r.status === 400 && r.body.error.code === 'LIMIT_TOO_HIGH', 'Hạn mức đề xuất không vượt 5 lần thu nhập');
        r = await call('POST', `/admin/credit-applications/${app.id}/appraise`, { decision: 'approve', limit: 20000000, note: 'Thu nhập ổn định, đề xuất 20 triệu' }, T.card);
        assert(r.status === 201 && r.body.approvalCode && r.body.level === 'supervisor', 'Chuyên viên thẻ lập tờ trình → chờ Kiểm soát viên');
        const creditCode = r.body.approvalCode;
        r = await call('POST', `/admin/credit-applications/${app.id}/appraise`, { decision: 'approve', limit: 20000000, note: 'Thu nhập ổn định, đề xuất 20 triệu' }, T.card);
        assert(r.status === 409 && r.body.error.code === 'ALREADY_PENDING', 'Một hồ sơ chỉ có 1 tờ trình chờ duyệt');
        r = await call('GET', '/cards', null, minh.accessToken);
        assert(!r.body.cards.some((c) => c.product === 'platinum'), 'Chưa được duyệt thì chưa phát hành thẻ');
        r = await decide(creditCode, T.card);
        assert(r.status === 403, 'Người lập không có quyền duyệt');
        r = await decide(creditCode, T.supervisor);
        assert(r.status === 200, 'Kiểm soát viên duyệt → phát hành thẻ hạn mức 20 triệu', r.body);
        r = await call('GET', '/cards', null, minh.accessToken);
        const plat = r.body.cards.find((c) => c.product === 'platinum');
        assert(plat && plat.creditLimit === 20000000 && r.body.creditApplication.status === 'approved', 'Khách có thẻ Platinum hạn mức 20 triệu');
        r = await call('POST', `/admin/cards/${plat.id}/lock`, { reason: 'Nghi ngờ giao dịch bất thường' }, T.card);
        assert(r.status === 200, 'Ngân hàng khoá thẻ');
        r = await call('POST', `/cards/${plat.id}/unlock`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 403 && r.body.error.code === 'CARD_LOCKED_BY_BANK', 'Khách không tự mở thẻ do ngân hàng khoá');
        r = await call('POST', `/admin/cards/${plat.id}/unlock`, { reason: 'Đã xác minh với chủ thẻ qua tổng đài' }, T.card);
        assert(r.status === 200, 'Chuyên viên thẻ mở khoá (có căn cứ)');

        console.log('Ví điện tử');
        r = await call('POST', '/wallets', { wallet: 'zalopay', dailyLimit: 2000000, verifyToken: 'sai' }, minh.accessToken);
        assert(r.status === 403, 'Liên kết ví: OTP sai bị chặn');
        r = await call('POST', '/me/otp', { purpose: 'confirm' }, minh.accessToken);
        const minhMail = (await call('GET', '/me', null, minh.accessToken)).body.email;
        const wvt = (await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(minhMail) })).body.verifyToken;
        r = await call('POST', '/wallets', { wallet: 'zalopay', dailyLimit: 2000000, verifyToken: wvt }, minh.accessToken);
        assert(r.status === 201 && r.body.link.wallet === 'zalopay', 'Liên kết ví bằng OTP email');
        r = await call('POST', '/wallets', { wallet: 'momo', dailyLimit: 2000000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 201 && r.body.link.wallet === 'momo', 'Liên kết ví MoMo bằng PIN');
        r = await call('POST', '/wallets', { wallet: 'momo', dailyLimit: 2000000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 409, 'Không liên kết trùng ví');
        let before = await balanceOf(duy.accessToken);
        r = await call('POST', '/wallets/momo/topup', { amount: 1500000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 201 && r.body.balance === before - 1500000, 'Nạp ví trừ tiền tài khoản');
        r = await call('POST', '/wallets/momo/topup', { amount: 600000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 400 && r.body.error.code === 'WALLET_LIMIT', 'Vượt hạn mức ví/ngày bị chặn');
        r = await call('POST', '/wallets/momo/withdraw', { amount: 500000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 201 && r.body.balance === before - 1000000, 'Rút tiền từ ví về tài khoản');
        r = await call('PATCH', '/wallets/momo', { enabled: false }, duy.accessToken);
        r = await call('POST', '/wallets/momo/topup', { amount: 20000, pinToken: await pinOf(duy.accessToken) }, duy.accessToken);
        assert(r.status === 403 && r.body.error.code === 'WALLET_DISABLED', 'Ví tạm khoá không nạp được');
        r = await call('GET', '/wallets', null, duy.accessToken);
        assert(r.body.links[0].usedToday === 1500000 && r.body.transactions.length === 2, 'Xem ví + giao dịch qua ví');
        r = await call('DELETE', '/wallets/momo', null, duy.accessToken);
        r = await call('GET', '/wallets', null, duy.accessToken);
        assert(r.body.links.length === 0, 'Huỷ liên kết ví');

        console.log('Vay (ký hợp đồng bằng OTP, nhân viên duyệt, giải ngân, trả nợ)');
        r = await call('POST', '/loans', { product: 'consumer', amount: 24000000, months: 12 }, nhi.accessToken);
        assert(r.status === 403 && r.body.error.code === 'OTP_REQUIRED', 'Nộp hồ sơ vay cần OTP');
        r = await call('POST', '/me/otp', { purpose: 'confirm' }, nhi.accessToken);
        const nhiEmail = (await call('GET', '/me', null, nhi.accessToken)).body.email;
        let vt = (await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(nhiEmail) })).body.verifyToken;
        r = await call('POST', '/loans', { product: 'consumer', amount: 24000000, months: 12, method: 'declining', purpose: 'Mua laptop',
            income: 12000000, job: 'Nhân viên văn phòng', verifyToken: vt }, nhi.accessToken);
        assert(r.status === 201 && r.body.status === 'pending' && r.body.schedule.length === 12, 'Nộp hồ sơ vay 24 triệu / 12 tháng');
        const loanCode = r.body.code;
        const sumPrincipal = r.body.schedule.reduce((s, x) => s + x.principal, 0);
        assert(sumPrincipal === 24000000, 'Lịch trả nợ: tổng gốc đúng bằng số tiền vay');
        r = await call('GET', '/admin/loans', null, T.credit);
        const pendingLoan = r.body.items.find((l) => l.code === loanCode);
        assert(pendingLoan && pendingLoan.grade, 'Chuyên viên tín dụng thấy hồ sơ vay kèm hạng thẻ điểm');
        r = await call('GET', `/admin/loans/${pendingLoan.id}`, null, T.credit);
        assert(r.body.debtToIncome > 0 && r.body.schedule.length === 12 && r.body.score.factors.length === 6 && r.body.score.cic.simulated === true
            && r.body.requiredLevel === 'supervisor', 'Chi tiết thẩm định: DTI, thẻ điểm 6 tiêu chí, cấp phê duyệt');
        r = await call('POST', `/admin/loans/${pendingLoan.id}/appraise`, { decision: 'approve', note: 'ngắn' }, T.credit);
        assert(r.status === 400 && r.body.error.code === 'NOTE_REQUIRED', 'Tờ trình phải có nhận xét thẩm định');
        before = await balanceOf(nhi.accessToken);
        r = await call('POST', `/admin/loans/${pendingLoan.id}/appraise`, { decision: 'approve', note: 'Thu nhập đủ trả nợ, DTI thấp, đề xuất cho vay' }, T.credit);
        assert(r.status === 201, 'Chuyên viên tín dụng lập tờ trình cho vay');
        const loanApproval = r.body.approvalCode;
        assert(await balanceOf(nhi.accessToken) === before, 'Chưa duyệt thì chưa giải ngân');
        r = await decide(loanApproval, T.supervisor, false);
        assert(r.status === 400 && r.body.error.code === 'REASON_REQUIRED', 'Không chấp thuận phải ghi lý do');
        r = await decide(loanApproval, T.supervisor);
        assert(r.status === 200 && /giải ngân/i.test(r.body.result), 'Kiểm soát viên duyệt → giải ngân', r.body);
        assert(await balanceOf(nhi.accessToken) === before + 24000000, 'Tiền giải ngân vào tài khoản');
        r = await decide(loanApproval, T.supervisor);
        assert(r.status === 404, 'Yêu cầu đã duyệt không còn trong hàng chờ (không giải ngân 2 lần)');
        r = await call('GET', `/loans/${loanCode}`, null, nhi.accessToken);
        const first = r.body.next;
        before = await balanceOf(nhi.accessToken);
        r = await call('POST', `/loans/${loanCode}/pay`, { pinToken: await pinOf(nhi.accessToken) }, nhi.accessToken);
        assert(r.status === 200 && r.body.paidPeriods === 1 && r.body.remainingPrincipal === 24000000 - first.principal, 'Trả kỳ 1');
        assert(await balanceOf(nhi.accessToken) === before - first.total, 'Trả nợ trừ đúng số tiền kỳ 1');
        r = await call('GET', `/loans/${loanCode}`, null, nhi.accessToken);
        const settle = r.body.settleAmount;
        before = await balanceOf(nhi.accessToken);
        r = await call('POST', `/loans/${loanCode}/settle`, { pinToken: await pinOf(nhi.accessToken) }, nhi.accessToken);
        assert(r.status === 200 && r.body.status === 'closed', 'Tất toán trước hạn');
        assert(await balanceOf(nhi.accessToken) === before - settle, 'Tất toán trừ dư nợ gốc + phí 1%');
        r = await call('POST', '/me/otp', { purpose: 'confirm' }, nhi.accessToken);
        await new Promise((s) => setTimeout(s, 200));
        r = await call('POST', '/me/otp', { purpose: 'confirm' }, duy.accessToken);
        const duyEmail = (await call('GET', '/me', null, duy.accessToken)).body.email;
        vt = (await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(duyEmail) })).body.verifyToken;
        r = await call('POST', '/loans', { product: 'business', amount: 500000000, months: 24, verifyToken: vt }, duy.accessToken);
        assert(r.status === 400 && r.body.error.code === 'NEED_COLLATERAL', 'Vay kinh doanh > 300 triệu cần tài sản đảm bảo');
        r = await call('POST', '/loans', { product: 'business', amount: 100000000, months: 24, verifyToken: vt,
            business: { name: 'Quán cà phê Duy', field: 'Ăn uống', taxCode: '0312345678', revenue: 60000000 } }, duy.accessToken);
        assert(r.status === 201, 'Nộp hồ sơ vay kinh doanh');
        const bizCode = r.body.code;
        r = await call('GET', '/admin/loans', null, T.credit);
        const bizLoan = r.body.items.find((l) => l.code === bizCode);
        r = await call('POST', `/admin/loans/${bizLoan.id}/appraise`, { decision: 'reject', note: 'Doanh thu khai báo chưa có chứng từ chứng minh' }, T.credit);
        assert(r.status === 400 && r.body.error.code === 'REASON_REQUIRED', 'Đề xuất từ chối phải có lý do gửi khách');
        r = await call('POST', `/admin/loans/${bizLoan.id}/appraise`,
            { decision: 'reject', reason: 'Doanh thu chưa đủ chứng từ', note: 'Doanh thu khai báo chưa có chứng từ chứng minh' }, T.credit);
        assert(r.status === 201, 'Lập tờ trình từ chối');
        r = await decide(r.body.approvalCode, T.director);
        assert(r.status === 200, 'Giám đốc duyệt được yêu cầu cấp Kiểm soát viên');
        r = await call('GET', `/loans/${bizCode}`, null, duy.accessToken);
        assert(r.body.status === 'rejected' && r.body.reason === 'Doanh thu chưa đủ chứng từ', 'Khách thấy hồ sơ bị từ chối kèm lý do');

        console.log('Chat với nhân viên');
        r = await call('GET', '/chat/messages', null, minh.accessToken);
        assert(r.body.items.length === 1 && r.body.items[0].sender === 'system', 'Mở chat có lời chào');
        r = await call('POST', '/chat/messages', { body: 'Cho em hỏi phí rút ATM ngoại mạng?' }, minh.accessToken);
        assert(r.status === 201, 'Khách gửi tin nhắn');
        r = await call('GET', '/admin/chats', null, T.cskh);
        const minhId = (await call('GET', '/me', null, minh.accessToken)).body.id;
        const thread = r.body.items.find((t) => String(t.userId) === String(minhId));
        assert(thread && thread.unread === 1, 'Nhân viên thấy tin chưa đọc');
        r = await call('POST', `/admin/chats/${thread.userId}/messages`, { body: 'Dạ phí 3.300đ/lần anh nhé.' }, T.cskh);
        assert(r.status === 201, 'Nhân viên trả lời');
        r = await call('GET', '/chat/messages?after=0', null, minh.accessToken);
        assert(r.body.items.some((m) => m.sender === 'staff' && m.body.includes('3.300')), 'Khách nhận câu trả lời');
        const fakeJpg = path.join(require('os').tmpdir(), 'chat-test.jpg');
        fs.writeFileSync(fakeJpg, Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.alloc(200, 7)]));
        r = await upload('/chat/images', {}, { image: fakeJpg }, minh.accessToken);
        assert(r.status === 201 && r.body.hasImage === true, 'Khách gửi ảnh trong chat');
        const imgMsg = r.body.id;
        let res2 = await fetch(`${BASE}/chat/messages/${imgMsg}/image`, { headers: { Authorization: 'Bearer ' + minh.accessToken } });
        assert(res2.status === 200 && (await res2.arrayBuffer()).byteLength === 204, 'Khách xem lại ảnh đã gửi');
        res2 = await fetch(`${BASE}/chat/messages/${imgMsg}/image`, { headers: { Authorization: 'Bearer ' + duy.accessToken } });
        assert(res2.status === 404, 'Người khác không xem được ảnh chat');
        res2 = await fetch(`${BASE}/admin/chats/images/${imgMsg}`, { headers: { Authorization: 'Bearer ' + T.cskh } });
        assert(res2.status === 200, 'Nhân viên xem ảnh khách gửi');
        await call('POST', `/admin/chats/${thread.userId}/close`, {}, T.cskh);
        r = await call('GET', '/chat/messages', null, minh.accessToken);
        assert(r.body.status === 'closed', 'Đóng cuộc trò chuyện');

        console.log('Thông báo đẩy');
        r = await call('POST', '/me/devices', { token: 'x'.repeat(40) }, minh.accessToken);
        assert(r.status === 200, 'Đăng ký FCM token');
        r = await call('POST', '/admin/notifications/broadcast', { title: 'Ưu đãi tháng 11', body: 'Hoàn tiền 5% khi thanh toán hoá đơn' }, T.cskh);
        assert(r.status === 201 && r.body.approvalCode && r.body.recipients >= 3, 'Thông báo hàng loạt phải chờ duyệt nội dung');
        r = await decide(r.body.approvalCode, T.supervisor);
        assert(r.status === 200 && /khách hàng/.test(r.body.result), 'Kiểm soát viên duyệt → thông báo được gửi');

        console.log('Hồ sơ khách hàng: che dữ liệu, ghi chú, khoá / mở khoá qua phê duyệt');
        const nhiId = (await call('GET', '/me', null, nhi.accessToken)).body.id;
        r = await call('GET', `/admin/customers?q=0912345678`, null, T.cskh);
        assert(r.body.total === 1 && r.body.items[0].phone === '091****678', 'Tìm khách theo SĐT, kết quả hiện SĐT đã che');
        r = await call('GET', `/admin/customers/${nhiId}`, null, T.cskh);
        assert(r.body.loans.length === 1 && r.body.transactions.length > 0 && r.body.canReveal && (!r.body.idNumber || r.body.idNumber.includes('*')),
            'Hồ sơ toàn cảnh: khoản vay, giao dịch; số CCCD đã che');
        r = await call('POST', `/admin/customers/${nhiId}/reveal`, {}, T.cskh);
        assert(r.status === 400 && r.body.error.code === 'REASON_REQUIRED', 'Xem dữ liệu đầy đủ phải nêu lý do');
        r = await call('POST', `/admin/customers/${nhiId}/reveal`, { reason: 'Khách gọi tổng đài, cần đối chiếu SĐT' }, T.cskh);
        assert(r.status === 200 && r.body.phone === '0912345678', 'Nêu lý do thì xem được, có ghi nhật ký');
        r = await call('POST', `/admin/customers/${nhiId}/reveal`, { reason: 'Muốn xem thử thông tin' }, T.card);
        assert(r.status === 403, 'Chức danh không có quyền thì không xem được dữ liệu đầy đủ');
        r = await call('POST', `/admin/customers/${nhiId}/notes`, { body: 'Khách báo mất điện thoại lúc 9h, yêu cầu khoá tạm' }, T.cskh);
        assert(r.status === 201, 'Ghi chú nội bộ về khách hàng');
        r = await call('POST', `/admin/customers/${nhiId}/lock`, { reason: 'Khách báo mất điện thoại' }, T.cskh);
        assert(r.status === 200, 'Giao dịch viên khoá tài khoản ngay');
        r = await call('GET', '/home', null, nhi.accessToken);
        assert(r.status === 401, 'Phiên của khách bị thu hồi ngay');
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026' });
        assert(r.status === 403 && r.body.error.code === 'ACCOUNT_LOCKED', 'Tài khoản bị khoá không đăng nhập được');
        r = await call('POST', `/admin/customers/${nhiId}/unlock`, {}, T.cskh);
        assert(r.status === 404, 'Không còn đường mở khoá trực tiếp');
        r = await call('POST', `/admin/customers/${nhiId}/unlock-request`, { reason: 'Khách đến quầy, đã đối chiếu CCCD bản gốc' }, T.cskh);
        assert(r.status === 201, 'Giao dịch viên đề nghị mở khoá');
        const unlockCode = r.body.approvalCode;
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026' });
        assert(r.status === 403, 'Chưa duyệt thì tài khoản vẫn khoá');
        r = await decide(unlockCode, T.supervisor);
        assert(r.status === 200, 'Kiểm soát viên duyệt mở khoá');
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026', deviceName: 'Test' });
        assert(r.status === 200, 'Mở khoá xong đăng nhập lại được');
        Object.assign(nhi, r.body);
        r = await call('GET', '/admin/transactions?type=loan', null, T.cskh);
        assert(r.body.total >= 3 && r.body.totalIn >= 24000000, 'Lọc giao dịch theo loại, có tổng ghi có / ghi nợ');
        let csv = await fetch(`${BASE}/admin/transactions/export?type=loan`, { headers: { Authorization: 'Bearer ' + T.cskh } });
        const csvBytes = Buffer.from(await csv.arrayBuffer());
        assert(csv.status === 200 && csv.headers.get('content-type').includes('text/csv') && csvBytes[0] === 0xEF && csvBytes[1] === 0xBB
            && csvBytes.toString('utf8').split('\r\n').length >= 4,
            'Xuất sao kê CSV mở được bằng Excel');

        console.log('Tra soát giao dịch + hoàn tiền qua 2 lớp duyệt');
        const duyAcc = (await call('GET', '/home', null, duy.accessToken)).body.account.accountNo;
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: duyAcc, amount: 200000, note: 'chuyen nham',
            pinToken: await pinOf(minh.accessToken), idempotencyKey: 'ts-' + Date.now() }, minh.accessToken);
        const wrongTx = r.body.transaction;
        r = await call('POST', '/cases', { txId: wrongTx.id, category: 'wrong_recipient', description: 'nhầm' }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'DESCRIPTION_REQUIRED', 'Tra soát phải mô tả rõ vấn đề');
        r = await call('POST', '/cases', { txId: wrongTx.id, category: 'wrong_recipient', description: 'Tôi nhập nhầm số tài khoản người nhận, nhờ ngân hàng hỗ trợ' }, minh.accessToken);
        assert(r.status === 201 && r.body.status === 'open' && r.body.txCode === wrongTx.code, 'Khách gửi yêu cầu tra soát cho 1 giao dịch');
        const caseCode = r.body.code;
        r = await call('POST', '/cases', { txId: wrongTx.id, category: 'other', description: 'Gửi thêm lần nữa cho chắc chắn' }, minh.accessToken);
        assert(r.status === 409, 'Một giao dịch không mở 2 phiếu tra soát cùng lúc');
        r = await call('POST', '/cases', { txId: wrongTx.id, category: 'other', description: 'Giao dịch này của người khác' }, nhi.accessToken);
        assert(r.status === 404, 'Không tra soát được giao dịch của người khác');
        r = await call('GET', '/admin/cases', null, T.cskh);
        const cs = r.body.items.find((x) => x.code === caseCode);
        assert(cs && cs.status === 'open' && !cs.overdue && cs.txAmount === 200000, 'Nhân viên thấy phiếu kèm giao dịch và hạn xử lý');
        r = await call('GET', '/admin/cases', null, T.credit);
        assert(r.status === 403, 'Chức danh khác không xem được phiếu tra soát');
        r = await call('POST', `/admin/cases/${cs.id}/assign`, {}, T.cskh);
        assert(r.status === 200, 'Nhận xử lý phiếu');
        await call('POST', `/admin/cases/${cs.id}/events`, { body: 'Đã liên hệ người nhận, đồng ý hoàn trả', internal: true }, T.cskh);
        await call('POST', `/admin/cases/${cs.id}/events`, { body: 'Ngân hàng đang liên hệ người nhận để hoàn trả, anh/chị vui lòng chờ.' }, T.cskh);
        r = await call('POST', `/cases/${caseCode}/reply`, { body: 'Cảm ơn ngân hàng, tôi chờ kết quả.' }, minh.accessToken);
        assert(r.status === 201, 'Khách bổ sung thông tin');
        r = await call('GET', `/cases/${caseCode}`, null, minh.accessToken);
        assert(r.body.status === 'processing' && r.body.events.some((e) => e.body.includes('đang liên hệ')) && !r.body.events.some((e) => e.body.includes('đồng ý hoàn trả')),
            'Khách thấy phản hồi, không thấy ghi chú nội bộ');
        r = await call('POST', `/admin/cases/${cs.id}/refund`, { amount: 300000, note: 'Người nhận đồng ý hoàn trả toàn bộ' }, T.cskh);
        assert(r.status === 400 && r.body.error.code === 'REFUND_TOO_HIGH', 'Hoàn tiền không vượt giá trị giao dịch');
        r = await call('POST', `/admin/cases/${cs.id}/refund`, { amount: 200000, note: 'Người nhận đồng ý hoàn trả toàn bộ' }, T.cskh);
        assert(r.status === 201, 'Đề nghị hoàn tiền → chờ duyệt');
        const refundCode = r.body.approvalCode;
        r = await call('POST', `/admin/cases/${cs.id}/resolve`, { resolution: 'Đã hoàn tiền cho khách hàng theo yêu cầu' }, T.cskh);
        assert(r.status === 400 && r.body.error.code === 'REFUND_PENDING', 'Còn hoàn tiền chờ duyệt thì chưa đóng phiếu');
        before = await balanceOf(minh.accessToken);
        r = await decide(refundCode, T.supervisor);
        assert(r.status === 200 && await balanceOf(minh.accessToken) === before + 200000, 'Kiểm soát viên duyệt → tiền hoàn về tài khoản khách', r.body);
        r = await call('POST', `/admin/cases/${cs.id}/resolve`, { resolution: 'Đã hoàn 200.000 VND về tài khoản của quý khách.' }, T.cskh);
        assert(r.status === 200, 'Đóng phiếu tra soát');
        r = await call('GET', `/cases/${caseCode}`, null, minh.accessToken);
        assert(r.body.status === 'resolved' && r.body.refundAmount === 200000 && r.body.resolution, 'Khách thấy kết quả và số tiền hoàn');
        r = await call('POST', `/admin/cases/${cs.id}/refund`, { amount: 1000, note: 'Thử hoàn thêm lần nữa xem sao' }, T.cskh);
        assert(r.status === 400, 'Phiếu đã đóng không hoàn tiền được nữa');

        console.log('Tham số hệ thống + cấp phê duyệt');
        r = await call('GET', '/admin/params', null, T.compliance);
        assert(r.body.items.find((x) => x.key === 'alert.large_tx').value === 100000000 && r.body.canPropose, 'Xem tham số hệ thống');
        r = await call('POST', '/admin/params/alert.large_tx', { value: 5, note: 'Hạ ngưỡng theo khuyến nghị kiểm toán nội bộ' }, T.compliance);
        assert(r.status === 400 && r.body.error.code === 'INVALID_VALUE', 'Giá trị ngoài khoảng cho phép bị từ chối');
        r = await call('POST', '/admin/params/alert.large_tx', { value: 10000000, note: 'Hạ ngưỡng theo khuyến nghị kiểm toán nội bộ' }, T.compliance);
        assert(r.status === 201, 'Tuân thủ đề nghị đổi tham số');
        const paramCode = r.body.approvalCode;
        r = await decide(paramCode, T.supervisor);
        assert(r.status === 403 && r.body.error.code === 'ABOVE_LIMIT', 'Vượt thẩm quyền Kiểm soát viên → phải lên Giám đốc');
        r = await decide(paramCode, T.director);
        assert(r.status === 200, 'Giám đốc duyệt → tham số có hiệu lực');
        r = await call('GET', '/admin/params', null, T.compliance);
        assert(r.body.items.find((x) => x.key === 'alert.large_tx').value === 10000000, 'Tham số đã đổi');
        r = await call('POST', '/admin/params/case.sla_hours', { value: 48, note: 'Rút ngắn thời hạn xử lý tra soát' }, T.supervisor);
        r = await call('GET', '/admin/approvals?mine=1', null, T.supervisor);
        const own = r.body.items.find((x) => x.type === 'param_change');
        assert(own && own.mine && !own.canDecide, 'Người lập thấy yêu cầu của mình, không có nút duyệt');
        await pool.query(`UPDATE approvals SET level = 'supervisor' WHERE id = $1`, [own.id]);
        r = await call('POST', `/admin/approvals/${own.id}/approve`, {}, T.supervisor);
        assert(r.status === 403 && r.body.error.code === 'FOUR_EYES', 'Không ai được tự duyệt yêu cầu của chính mình');
        let dbRefused = false;
        try {
            await pool.query(`UPDATE approvals SET checker_id = maker_id, status = 'approved' WHERE id = $1`, [own.id]);
        } catch (e) {
            dbRefused = true;
        }
        assert(dbRefused, 'CSDL cũng chặn người duyệt trùng người lập (ràng buộc CHECK)');
        r = await call('POST', `/admin/approvals/${own.id}/cancel`, {}, T.supervisor);
        assert(r.status === 200, 'Người lập rút lại yêu cầu');

        console.log('Giám sát giao dịch đáng ngờ');
        const sender = (await balanceOf(duy.accessToken)) > 10200000 ? duy : minh;
        const senderPhone = sender === duy ? '0987654321' : '0901234567';
        const nhiAcc = (await call('GET', '/home', null, nhi.accessToken)).body.account.accountNo;
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: nhiAcc, amount: 10000000,
            pinToken: await pinOf(sender.accessToken), idempotencyKey: 'big-' + Date.now() }, sender.accessToken);
        assert(r.status === 201 || r.status === 200, 'Chuyển 10 triệu (bằng ngưỡng cảnh báo mới)', r.body);
        for (let i = 0; i < 5; i++) {
            await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: nhiAcc, amount: 10000 + i,
                pinToken: await pinOf(sender.accessToken), idempotencyKey: `vel-${Date.now()}-${i}` }, sender.accessToken);
        }
        r = await call('POST', '/admin/alerts/scan', {}, T.compliance);
        assert(r.body.scanned >= 12, 'Bộ quy tắc quét các giao dịch mới phát sinh', r.body);
        r = await call('GET', '/admin/alerts', null, T.compliance);
        const big = r.body.items.find((x) => x.rule === 'large_tx');
        const vel = r.body.items.find((x) => x.rule === 'velocity');
        assert(big && big.severity === 'high' && big.txAmount === 10000000, 'Cảnh báo giao dịch giá trị lớn');
        assert(vel && /lệnh chuyển đi/.test(vel.detail), 'Cảnh báo chuyển tiền dồn dập');
        r = await call('POST', '/admin/alerts/scan', {}, T.compliance);
        r = await call('GET', '/admin/alerts', null, T.compliance);
        assert(r.body.items.filter((x) => x.rule === 'velocity').length === 1, 'Không báo trùng cùng một hành vi');
        r = await call('POST', `/admin/alerts/${vel.id}/resolve`, { outcome: 'cleared', note: 'Khách chia tiền nhóm, đã gọi xác nhận' }, T.supervisor);
        assert(r.status === 403, 'Chỉ bộ phận tuân thủ được kết luận cảnh báo');
        r = await call('POST', `/admin/alerts/${vel.id}/resolve`, { outcome: 'cleared', note: 'Khách chia tiền nhóm, đã gọi xác nhận' }, T.compliance);
        assert(r.status === 200, 'Kết luận cảnh báo hợp lệ');
        r = await call('POST', `/admin/alerts/${big.id}/resolve`, { outcome: 'confirmed', note: 'Không liên hệ được chủ tài khoản', lockCustomer: true }, T.compliance);
        assert(r.status === 200, 'Xác nhận rủi ro + phong toả tài khoản');
        r = await call('POST', '/auth/login', { phone: senderPhone, password: 'Bank@2026' });
        assert(r.status === 403 && r.body.error.code === 'ACCOUNT_LOCKED', 'Tài khoản bị phong toả theo cảnh báo');
        const senderId = big.userId;
        r = await call('POST', `/admin/customers/${senderId}/unlock-request`, { reason: 'Chủ tài khoản đã đến quầy xác minh giao dịch' }, T.compliance);
        r = await decide(r.body.approvalCode, T.supervisor);
        r = await call('POST', '/auth/login', { phone: senderPhone, password: 'Bank@2026', deviceName: 'Test' });
        assert(r.status === 200, 'Gỡ phong toả qua phê duyệt');
        Object.assign(sender, r.body);

        console.log('Báo cáo, đối soát, nhật ký kiểm toán');
        r = await call('GET', '/admin/reports/daily', null, T.supervisor);
        assert(r.status === 200 && r.body.lines.length > 0 && r.body.txCount > 10 && r.body.disbursed.n >= 1 && r.body.cases.opened >= 1 && r.body.cases.refunded === 200000,
            'Báo cáo cuối ngày', r.body);
        r = await call('GET', '/admin/reports/daily', null, T.cskh);
        assert(r.status === 403, 'Giao dịch viên không xem báo cáo');
        r = await call('GET', '/admin/reports/reconciliation', null, T.director);
        assert(r.status === 200 && r.body.ok === true && r.body.accounts >= 3 && r.body.entries > 20, 'Đối soát sổ cái: số dư khớp từng bút toán', r.body);
        await pool.query('UPDATE accounts SET balance = balance + 1 WHERE id = (SELECT MIN(id) FROM accounts)');
        r = await call('GET', '/admin/reports/reconciliation', null, T.director);
        assert(r.body.ok === false && r.body.balanceMismatches.length === 1, 'Sửa số dư ngoài luồng bị đối soát phát hiện');
        await pool.query('UPDATE accounts SET balance = balance - 1 WHERE id = (SELECT MIN(id) FROM accounts)');
        r = await call('GET', '/admin/reports/portfolio', null, T.director);
        assert(r.body.groups.length === 5 && r.body.badDebtRatio === 0, 'Báo cáo chất lượng dư nợ theo 5 nhóm');
        r = await call('GET', '/admin/audit-logs?limit=200', null, adminT);
        const acts = r.body.items.map((x) => x.action);
        assert(['APPROVE_LOAN_DECISION', 'REQUEST_LOAN_DECISION', 'LOCK_CUSTOMER', 'REVEAL_PII', 'APPROVE_REFUND', 'CREATE_STAFF', 'LOGIN'].every((x) => acts.includes(x))
            && r.body.items.every((x) => x.hash), 'Nhật ký ghi đủ thao tác, mỗi dòng có mã băm', acts);
        const lockRow = r.body.items.find((x) => x.action === 'LOCK_CUSTOMER');
        assert(lockRow.before && lockRow.after.status === 'locked' && lockRow.role, 'Nhật ký lưu giá trị trước / sau và chức danh');
        r = await call('GET', '/admin/audit-logs', null, T.cskh);
        assert(r.status === 403, 'Giao dịch viên không xem được nhật ký');
        r = await call('GET', '/admin/audit-logs/verify', null, T.compliance);
        assert(r.body.ok === true && r.body.total > 30, 'Chuỗi băm nhật ký nguyên vẹn');
        let blocked = false;
        try {
            await pool.query(`UPDATE audit_logs SET detail = 'da sua' WHERE id = $1`, [lockRow.id]);
        } catch (e) {
            blocked = true;
        }
        try {
            await pool.query('DELETE FROM audit_logs WHERE id = $1', [lockRow.id]);
            blocked = false;
        } catch (e) { /* đúng: bị chặn */ }
        assert(blocked, 'CSDL chặn sửa / xoá nhật ký');
        const original = (await pool.query('SELECT detail FROM audit_logs WHERE id = $1', [lockRow.id])).rows[0].detail;
        await pool.query('ALTER TABLE audit_logs DISABLE TRIGGER trg_audit_logs_guard');
        await pool.query(`UPDATE audit_logs SET detail = 'da sua' WHERE id = $1`, [lockRow.id]);
        r = await call('GET', '/admin/audit-logs/verify', null, T.compliance);
        assert(r.body.ok === false && String(r.body.brokenAt) === String(lockRow.id), 'Cố tình gỡ chặn để sửa 1 dòng → kiểm tra chuỗi băm chỉ ra đúng dòng bị sửa');
        await pool.query('UPDATE audit_logs SET detail = $2 WHERE id = $1', [lockRow.id, original]);
        await pool.query('ALTER TABLE audit_logs ENABLE TRIGGER trg_audit_logs_guard');
        csv = await fetch(`${BASE}/admin/audit-logs/export`, { headers: { Authorization: 'Bearer ' + adminT } });
        assert(csv.status === 200 && (await csv.text()).includes('LOCK_CUSTOMER'), 'Xuất nhật ký ra CSV');

        console.log('Quản trị tài khoản nhân viên');
        r = await call('GET', '/admin/logins', null, adminT);
        assert(r.body.items.some((x) => x.result === 'wrong_totp') && r.body.items.some((x) => x.result === 'ok') && r.body.items.some((x) => x.result === 'wrong_password'),
            'Lịch sử đăng nhập ghi cả lần đúng lẫn lần sai');
        await pool.query(`UPDATE staff_sessions SET last_seen_at = now() - interval '16 minutes' WHERE ended_at IS NULL
            AND staff_id = (SELECT id FROM staff WHERE username = 'nv.director')`);
        r = await call('GET', '/admin/me', null, T.director);
        assert(r.status === 401 && r.body.error.code === 'SESSION_IDLE', 'Không thao tác 15 phút thì hết phiên');
        const staffList = (await call('GET', '/admin/staff', null, adminT)).body.items;
        const cardStaff = staffList.find((x) => x.username === 'nv.card');
        const me = staffList.find((x) => x.username === 'admin');
        r = await call('PATCH', `/admin/staff/${me.id}`, { active: false }, adminT);
        assert(r.status === 400, 'Không tự vô hiệu hoá tài khoản của mình');
        r = await call('PATCH', `/admin/staff/${cardStaff.id}`, { role: 'cskh' }, adminT);
        assert(r.status === 200 && r.body.role === 'cskh', 'Đổi chức danh nhân viên');
        r = await call('GET', '/admin/me', null, T.card);
        assert(r.status === 401, 'Đổi chức danh thì phiên đang mở của người đó kết thúc');
        r = await call('POST', `/admin/staff/${cardStaff.id}/reset-password`, {}, adminT);
        assert(r.status === 200 && r.body.tempPassword.length >= 12, 'Cấp lại mật khẩu tạm');
        const temp2 = r.body.tempPassword;
        r = await call('POST', '/admin/auth/login', { username: 'nv.card', password: temp2 });
        assert(r.body.next === 'password', 'Mật khẩu tạm: đăng nhập phải đổi ngay');
        r = await call('POST', '/admin/auth/password', { ticket: r.body.ticket, newPassword: 'Nv#card2026xy' });
        assert(r.status === 400 && r.body.error.code === 'PASSWORD_REUSED', 'Không dùng lại mật khẩu cũ');
        r = await call('POST', `/admin/staff/${cardStaff.id}/reset-2fa`, {}, adminT);
        assert(r.status === 200, 'Đặt lại xác thực 2 bước khi nhân viên mất điện thoại');
        for (let i = 0; i < 5; i++) await call('POST', '/admin/auth/login', { username: 'nv.card', password: 'sai-mat-khau' });
        r = await call('POST', '/admin/auth/login', { username: 'nv.card', password: temp2 });
        assert(r.status === 423 && r.body.error.code === 'STAFF_LOCKED', 'Sai 5 lần thì khoá tài khoản nhân viên 15 phút');
        T.card = null;

        if (!HAS_FACES) {
            console.log(`(Bỏ qua phần khuôn mặt: không có ảnh test trong ${TESTDATA})`);
        } else {
            const img = (n) => path.join(TESTDATA, n);
            console.log('eKYC gửi ảnh + nhân viên duyệt');
            const email = `ekyc${Date.now()}@example.com`;
            const phone = '09' + String(Date.now()).slice(-8);
            r = await call('POST', '/auth/otp', { purpose: 'register', phone, email });
            vt = (await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(email) })).body.verifyToken;
            const fresh = (await call('POST', '/auth/register', { verifyToken: vt, fullName: 'Trần Văn Kiểm', phone, email, password: 'Matkhau123', pin: '246813' })).body;
            r = await upload('/me/ekyc', { idNumber: '079299001111', fullName: 'Tran Van Kiem', dob: '01/01/2000' },
                { front: img('face_b.jpg'), back: img('face_b.jpg'), selfie: img('face_b.jpg') }, fresh.accessToken);
            assert(r.status === 400 && r.body.error.code === 'NAME_MISMATCH', 'Tên trên CCCD phải khớp tên tài khoản');
            r = await upload('/me/ekyc', { idNumber: '079299001111', fullName: 'Trần Văn Kiểm', dob: '01/01/2000', gender: 'Nam', issuedDate: '10/05/2021', address: 'TP.HCM' },
                { front: img('face_a.jpg'), back: img('face_a.jpg'), selfie: path.join(TESTDATA, 'noface.jpg') }, fresh.accessToken);
            assert(r.status === 400 && r.body.error.code === 'NO_FACE', 'Ảnh chân dung không có mặt bị từ chối');
            r = await upload('/me/ekyc', { idNumber: '079299001111', fullName: 'Trần Văn Kiểm', dob: '01/01/2000', gender: 'Nam', issuedDate: '10/05/2021', address: 'TP.HCM' },
                { front: img('face_a.jpg'), back: img('face_a.jpg'), selfie: img('face_a.jpg') }, fresh.accessToken);
            assert(r.status === 201 && r.body.ekycStatus === 'pending', 'Gửi hồ sơ eKYC → chờ duyệt');
            r = await call('GET', '/admin/ekyc', null, T.cskh);
            const ek = r.body.items.find((e) => e.idNumber === '079299001111');
            assert(ek && ek.faceCheck === 'ok', 'Nhân viên thấy hồ sơ, máy đã kiểm tra có khuôn mặt');
            const imgRes = await fetch(`${BASE}/admin/ekyc/${ek.id}/image/selfie`, { headers: { Authorization: 'Bearer ' + T.cskh } });
            assert(imgRes.status === 200 && imgRes.headers.get('content-type').includes('image'), 'Nhân viên xem được ảnh');
            const noAuth = await fetch(`${BASE}/admin/ekyc/${ek.id}/image/selfie`);
            assert(noAuth.status === 401, 'Không đăng nhập thì không xem được ảnh');
            r = await upload('/face/verify', {}, { image: img('face_a.jpg') }, fresh.accessToken);
            assert(r.status === 403 && r.body.error.code === 'EKYC_REQUIRED', 'Chưa duyệt eKYC thì chưa dùng khuôn mặt');
            r = await call('POST', `/admin/ekyc/${ek.id}/approve`, {}, T.credit);
            assert(r.status === 403, 'Chức danh không có quyền thì không duyệt được eKYC');
            r = await call('POST', `/admin/ekyc/${ek.id}/approve`, {}, T.cskh);
            assert(r.status === 200, 'Duyệt eKYC');
            r = await call('GET', '/me/ekyc', null, fresh.accessToken);
            assert(r.body.ekycStatus === 'verified', 'Khách đã xác thực CCCD');

            console.log('Xác thực khuôn mặt (so với ảnh eKYC)');
            r = await upload('/face/verify', {}, { image: img('face_b.jpg') }, fresh.accessToken);
            assert(r.status === 403 && r.body.error.code === 'FACE_MISMATCH', 'Mặt người khác bị từ chối');
            r = await upload('/face/verify', {}, { image: img('face_a2.jpg') }, fresh.accessToken);
            assert(r.status === 200 && r.body.faceToken && !r.body.enrolled, 'Đúng chủ tài khoản → faceToken', r.body);
            const faceToken = r.body.faceToken;
            // nạp thêm tiền cho tài khoản mới để chuyển > 10 triệu
            await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: (await call('GET', '/home', null, fresh.accessToken)).body.account.accountNo,
                amount: 5000000, pinToken: await pinOf(nhi.accessToken), idempotencyKey: 'nap-' + Date.now() }, nhi.accessToken);
            r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '1029384756', amount: 12000000, pinToken: await pinOf(fresh.accessToken, '246813') }, fresh.accessToken);
            assert(r.status === 403 && r.body.error.code === 'FACE_REQUIRED', 'Chuyển 12 triệu không có faceToken bị chặn');
            r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '1029384756', amount: 12000000, faceToken, pinToken: await pinOf(fresh.accessToken, '246813') }, fresh.accessToken);
            assert(r.status === 201 && r.body.transaction.faceVerified === true, 'Chuyển 12 triệu với faceToken thật');
            r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '1029384756', amount: 11000000, faceToken, pinToken: await pinOf(fresh.accessToken, '246813') }, fresh.accessToken);
            assert(r.status === 403 && r.body.error.code === 'FACE_REQUIRED', 'faceToken chỉ dùng 1 lần');

            console.log('Đăng nhập bằng khuôn mặt');
            r = await upload('/auth/face-login', { refreshToken: fresh.refreshToken }, { image: img('face_b.jpg') });
            assert(r.status === 403, 'Mặt người khác không đăng nhập được');
            r = await upload('/auth/face-login', { refreshToken: fresh.refreshToken }, { image: img('face_a2.jpg') });
            assert(r.status === 200 && r.body.accessToken && r.body.refreshToken !== fresh.refreshToken, 'Đăng nhập bằng khuôn mặt + xoay vòng refresh token');

            console.log('Tài khoản cũ (đã eKYC trước đây, chưa có ảnh mẫu)');
            r = await upload('/face/verify', {}, { image: img('face_b.jpg') }, duy.accessToken);
            assert(r.status === 200 && r.body.enrolled === true, 'Lần đầu lấy làm khuôn mặt mẫu');
            r = await upload('/face/verify', {}, { image: img('face_a.jpg') }, duy.accessToken);
            assert(r.status === 403 && r.body.error.code === 'FACE_MISMATCH', 'Các lần sau so với mẫu đã lưu');
        }

        console.log(`\nĐạt ${passed} kiểm tra.`);
    } catch (e) {
        console.error('\n' + e.message);
        console.error('--- log server (cuối) ---\n' + logs.split('\n').filter((l) => !l.startsWith('20')).slice(-25).join('\n'));
        process.exitCode = 1;
    } finally {
        server.kill();
        await pool.end().catch(() => {});
    }
}

main();
