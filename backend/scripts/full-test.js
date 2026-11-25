// Kiểm tra các chức năng bổ sung cuối kỳ: thẻ, vay, ví, eKYC gửi ảnh + duyệt, khuôn mặt, chat, thông báo đẩy, web admin.
// Chạy trên CSDL vừa seed: node db/seed.js --reset && node scripts/full-test.js
// Ảnh khuôn mặt để test (không kèm trong repo): đặt TESTDATA=thư mục chứa face_a.jpg, face_a2.jpg (cùng người), face_b.jpg (người khác).
require('dotenv').config();
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');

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

async function main() {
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

        console.log('Web admin – đăng nhập nhân viên');
        let r = await call('POST', '/admin/auth/login', { username: 'admin', password: 'sai' });
        assert(r.status === 401, 'Sai mật khẩu nhân viên bị từ chối');
        r = await call('POST', '/admin/auth/login', { username: 'admin', password: process.env.ADMIN_PASSWORD || 'Admin@2026' });
        assert(r.status === 200 && r.body.token && r.body.staff.role === 'admin', 'Quản trị viên đăng nhập');
        const admin = r.body.token;
        r = await call('GET', '/admin/dashboard', null, minh.accessToken);
        assert(r.status === 401, 'Token khách hàng không vào được API nhân viên');
        r = await call('GET', '/admin/dashboard', null, admin);
        assert(r.status === 200 && r.body.customers.total >= 3 && r.body.last7Days.length === 7, 'Dashboard có số liệu 7 ngày');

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
        r = await call('GET', '/admin/credit-applications', null, admin);
        const app = r.body.items.find((a) => a.phone === '0901234567');
        assert(app && app.requestedLimit === 30000000, 'Nhân viên thấy hồ sơ chờ duyệt');
        r = await call('POST', `/admin/credit-applications/${app.id}/approve`, { limit: 20000000 }, admin);
        assert(r.status === 200, 'Duyệt hồ sơ, hạn mức 20 triệu');
        r = await call('GET', '/cards', null, minh.accessToken);
        const plat = r.body.cards.find((c) => c.product === 'platinum');
        assert(plat && plat.creditLimit === 20000000 && r.body.creditApplication.status === 'approved', 'Khách có thẻ Platinum hạn mức 20 triệu');
        r = await call('POST', `/admin/cards/${plat.id}/lock`, { reason: 'Nghi ngờ giao dịch bất thường' }, admin);
        assert(r.status === 200, 'Ngân hàng khoá thẻ');
        r = await call('POST', `/cards/${plat.id}/unlock`, { pinToken: await pinOf(minh.accessToken) }, minh.accessToken);
        assert(r.status === 403 && r.body.error.code === 'CARD_LOCKED_BY_BANK', 'Khách không tự mở thẻ do ngân hàng khoá');
        await call('POST', `/admin/cards/${plat.id}/unlock`, {}, admin);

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
        r = await call('GET', '/admin/loans', null, admin);
        const pendingLoan = r.body.items.find((l) => l.code === loanCode);
        assert(pendingLoan, 'Nhân viên thấy hồ sơ vay');
        r = await call('GET', `/admin/loans/${pendingLoan.id}`, null, admin);
        assert(r.body.debtToIncome > 0 && r.body.schedule.length === 12, 'Nhân viên xem chi tiết + tỷ lệ trả nợ/thu nhập');
        before = await balanceOf(nhi.accessToken);
        r = await call('POST', `/admin/loans/${pendingLoan.id}/approve`, {}, admin);
        assert(r.status === 200 && r.body.status === 'active' && r.body.firstDue, 'Duyệt + giải ngân');
        assert(await balanceOf(nhi.accessToken) === before + 24000000, 'Tiền giải ngân vào tài khoản');
        r = await call('POST', `/admin/loans/${pendingLoan.id}/approve`, {}, admin);
        assert(r.status === 400, 'Không giải ngân 2 lần');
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
        r = await call('GET', '/admin/loans', null, admin);
        const bizLoan = r.body.items.find((l) => l.code === (r.body.items[0] && r.body.items[0].code));
        r = await call('POST', `/admin/loans/${bizLoan.id}/reject`, {}, admin);
        assert(r.status === 400, 'Từ chối phải có lý do');
        r = await call('POST', `/admin/loans/${bizLoan.id}/reject`, { reason: 'Doanh thu chưa đủ chứng từ' }, admin);
        assert(r.body.status === 'rejected', 'Từ chối hồ sơ vay');

        console.log('Chat với nhân viên');
        r = await call('GET', '/chat/messages', null, minh.accessToken);
        assert(r.body.items.length === 1 && r.body.items[0].sender === 'system', 'Mở chat có lời chào');
        r = await call('POST', '/chat/messages', { body: 'Cho em hỏi phí rút ATM ngoại mạng?' }, minh.accessToken);
        assert(r.status === 201, 'Khách gửi tin nhắn');
        r = await call('GET', '/admin/chats', null, admin);
        const thread = r.body.items.find((t) => t.phone === '0901234567');
        assert(thread && thread.unread === 1, 'Nhân viên thấy tin chưa đọc');
        r = await call('POST', `/admin/chats/${thread.userId}/messages`, { body: 'Dạ phí 3.300đ/lần anh nhé.' }, admin);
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
        res2 = await fetch(`${BASE}/admin/chats/images/${imgMsg}`, { headers: { Authorization: 'Bearer ' + admin } });
        assert(res2.status === 200, 'Nhân viên xem ảnh khách gửi');
        await call('POST', `/admin/chats/${thread.userId}/close`, {}, admin);
        r = await call('GET', '/chat/messages', null, minh.accessToken);
        assert(r.body.status === 'closed', 'Đóng cuộc trò chuyện');

        console.log('Thông báo đẩy');
        r = await call('POST', '/me/devices', { token: 'x'.repeat(40) }, minh.accessToken);
        assert(r.status === 200, 'Đăng ký FCM token');
        r = await call('POST', '/admin/notifications/broadcast', { title: 'Ưu đãi tháng 11', body: 'Hoàn tiền 5% khi thanh toán hoá đơn' }, admin);
        assert(r.body.sent >= 3, 'Gửi thông báo khuyến mãi cho mọi khách hàng');

        console.log('Khoá / mở khoá khách hàng');
        const nhiId = (await call('GET', '/me', null, nhi.accessToken)).body.id;
        r = await call('POST', `/admin/customers/${nhiId}/lock`, { reason: 'Khách báo mất điện thoại' }, admin);
        assert(r.status === 200, 'Nhân viên khoá tài khoản');
        r = await call('GET', '/home', null, nhi.accessToken);
        assert(r.status === 401, 'Phiên của khách bị thu hồi ngay');
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026' });
        assert(r.status === 403 && r.body.error.code === 'ACCOUNT_LOCKED', 'Tài khoản bị khoá không đăng nhập được');
        await call('POST', `/admin/customers/${nhiId}/unlock`, {}, admin);
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026' });
        assert(r.status === 200, 'Mở khoá xong đăng nhập lại được');
        r = await call('GET', `/admin/customers?q=0912345678`, null, admin);
        assert(r.body.total === 1, 'Tìm khách theo SĐT');
        r = await call('GET', `/admin/customers/${nhiId}`, null, admin);
        assert(r.body.loans.length === 1 && r.body.transactions.length > 0, 'Hồ sơ khách: khoản vay + giao dịch');
        r = await call('GET', '/admin/transactions?type=loan', null, admin);
        assert(r.body.total >= 3, 'Lọc giao dịch theo loại');

        console.log('Nhân viên & nhật ký');
        const staffUser = 'nv' + Date.now().toString().slice(-6);
        r = await call('POST', '/admin/staff', { username: staffUser, fullName: 'Nguyễn Thị Lan', role: 'staff', password: 'Nhanvien123' }, admin);
        assert(r.status === 201, 'Tạo tài khoản nhân viên');
        const lan = (await call('POST', '/admin/auth/login', { username: staffUser, password: 'Nhanvien123' })).body.token;
        r = await call('GET', '/admin/staff', null, lan);
        assert(r.status === 403, 'Nhân viên thường không quản lý được nhân viên');
        r = await call('GET', '/admin/audit-logs', null, admin);
        assert(r.body.items.some((a) => a.action === 'APPROVE_LOAN') && r.body.items.some((a) => a.action === 'LOCK_CUSTOMER'), 'Nhật ký ghi lại thao tác');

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
            r = await call('GET', '/admin/ekyc', null, admin);
            const ek = r.body.items.find((e) => e.idNumber === '079299001111');
            assert(ek && ek.faceCheck === 'ok', 'Nhân viên thấy hồ sơ, máy đã kiểm tra có khuôn mặt');
            const imgRes = await fetch(`${BASE}/admin/ekyc/${ek.id}/image/selfie`, { headers: { Authorization: 'Bearer ' + admin } });
            assert(imgRes.status === 200 && imgRes.headers.get('content-type').includes('image'), 'Nhân viên xem được ảnh');
            const noAuth = await fetch(`${BASE}/admin/ekyc/${ek.id}/image/selfie`);
            assert(noAuth.status === 401, 'Không đăng nhập thì không xem được ảnh');
            r = await upload('/face/verify', {}, { image: img('face_a.jpg') }, fresh.accessToken);
            assert(r.status === 403 && r.body.error.code === 'EKYC_REQUIRED', 'Chưa duyệt eKYC thì chưa dùng khuôn mặt');
            r = await call('POST', `/admin/ekyc/${ek.id}/approve`, {}, admin);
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
                amount: 5000000, pinToken: await pinOf(duy.accessToken), idempotencyKey: 'nap-' + Date.now() }, duy.accessToken);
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
    }
}

main();
