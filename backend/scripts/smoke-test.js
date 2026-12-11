// Chạy thử toàn bộ luồng chính trên máy dev (CSDL đã seed, chưa cấu hình SMTP để đọc OTP từ log).
// node scripts/smoke-test.js
const { spawn } = require('child_process');
const path = require('path');

const PORT = 3999;
const BASE = `http://127.0.0.1:${PORT}/api/v1`;
let logs = '';
let passed = 0;

/** 1 bước kiểm tra, sai thì dừng. */
function assert(cond, msg) {
    if (!cond) throw new Error('FAIL: ' + msg);
    passed++;
    console.log('  ✓ ' + msg);
}

/** Gọi 1 API, trả { status, body }. */
async function call(method, url, body, token) {
    const res = await fetch(BASE + url, {
        method,
        headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
        body: body ? JSON.stringify(body) : undefined
    });
    const json = await res.json().catch(() => ({}));
    return { status: res.status, body: json };
}

/** Đọc mã OTP mới nhất từ log của server (máy thử không gửi mail thật). */
async function lastOtp(email) {
    for (let i = 0; i < 20; i++) {
        const re = new RegExp(`to=${email.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}[\\s\\S]*?(\\d{6})`, 'g');
        let m, code = null;
        while ((m = re.exec(logs))) code = m[1];
        if (code) return code;
        await new Promise((r) => setTimeout(r, 100));
    }
    throw new Error('Không thấy OTP trong log');
}

/**
 * Bộ kiểm tra nhanh các luồng cốt lõi (đăng ký, đăng nhập, chuyển tiền, lịch sử, hoá đơn, tiết kiệm). Chạy vài giây,
 * dùng sau mỗi lần sửa để biết có làm hỏng gì cơ bản không; kiểm tra đầy đủ thì chạy full-test.js.
 */
async function main() {
    const server = spawn(process.execPath, [path.join(__dirname, '..', 'src', 'server.js')], {
        env: { ...process.env, PORT, SMTP_HOST: '', SMTP_USER: '' }
    });
    server.stdout.on('data', (d) => { logs += d.toString(); });
    server.stderr.on('data', (d) => { logs += d.toString(); });
    await new Promise((r) => setTimeout(r, 1200));

    try {
        console.log('Health');
        let r = await call('GET', '/health');
        assert(r.status === 200 && r.body.database === 'ok', 'API và CSDL hoạt động');

        console.log('Đăng nhập');
        r = await call('POST', '/auth/login', { phone: '0901234567', password: 'sai-mat-khau1' });
        assert(r.status === 401, 'Sai mật khẩu bị từ chối');
        r = await call('POST', '/auth/login', { phone: '0901234567', password: 'Bank@2026', deviceName: 'Test' });
        assert(r.status === 200 && r.body.accessToken, 'Minh đăng nhập được');
        const minh = r.body;
        r = await call('POST', '/auth/login', { phone: '0987654321', password: 'Bank@2026', deviceName: 'Test' });
        const duy = r.body;
        assert(r.status === 200, 'Duy đăng nhập được');

        console.log('Trang chủ');
        r = await call('GET', '/home', null, minh.accessToken);
        assert(r.status === 200 && r.body.account.accountNo === '1029384756', 'GET /home trả số tài khoản');
        const before = r.body.account.balance;
        const duyHome = await call('GET', '/home', null, duy.accessToken);
        const duyBefore = duyHome.body.account.balance;
        r = await call('GET', '/home');
        assert(r.status === 401, 'Không có token thì bị chặn');

        console.log('Tra cứu người nhận');
        r = await call('GET', '/accounts/lookup?bankCode=BAPP&accountNo=5566778890', null, minh.accessToken);
        assert(r.body.name === 'PHẠM BẢO DUY', 'Tra tên tài khoản nội bộ');
        r = await call('GET', '/accounts/lookup?bankCode=VCB&accountNo=1023456789', null, minh.accessToken);
        assert(r.body.name === 'TRẦN THỊ MAI', 'Tra tên tài khoản liên ngân hàng');
        r = await call('GET', '/accounts/lookup?bankCode=BAPP&accountNo=9999999999', null, minh.accessToken);
        assert(r.status === 404, 'Số tài khoản không tồn tại trả 404');

        console.log('PIN');
        r = await call('POST', '/me/pin/verify', { pin: '000000' }, minh.accessToken);
        assert(r.status === 400 && r.body.error.attemptsLeft === 2, 'Sai PIN còn 2 lần');
        r = await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken);
        assert(r.body.pinToken, 'Đúng PIN nhận pinToken');
        let pinToken = r.body.pinToken;

        console.log('Chuyển tiền nội bộ');
        const key = 'test-' + Date.now();
        r = await call('POST', '/transfers', {
            bankCode: 'BAPP', accountNo: '5566778890', amount: 123000, note: 'test chuyen tien', pinToken, idempotencyKey: key
        }, minh.accessToken);
        assert(r.status === 201 && r.body.balance === before - 123000, 'Trừ tiền người gửi');
        const txId = r.body.transaction.id;
        r = await call('POST', '/transfers', {
            bankCode: 'BAPP', accountNo: '5566778890', amount: 123000, note: 'test chuyen tien', pinToken, idempotencyKey: key
        }, minh.accessToken);
        assert(r.status === 200 && r.body.duplicated && r.body.balance === before - 123000, 'Gửi lại cùng key không trừ tiền 2 lần');
        r = await call('POST', '/transfers', {
            bankCode: 'BAPP', accountNo: '5566778890', amount: 123000, note: 'x', pinToken
        }, minh.accessToken);
        assert(r.status === 403, 'pinToken chỉ dùng 1 lần');
        r = await call('GET', '/home', null, duy.accessToken);
        assert(r.body.account.balance === duyBefore + 123000, 'Cộng tiền người nhận');
        assert(r.body.recentTransactions[0].direction === 'in' && r.body.recentTransactions[0].counterpartyName === 'VƯƠNG HUY MINH',
            'Người nhận thấy giao dịch tiền vào');
        r = await call('GET', '/notifications/since/0', null, duy.accessToken);
        assert(r.body.some((n) => n.title === 'Biến động số dư' && n.body.includes('+123.000')), 'Người nhận có thông báo biến động số dư');

        console.log('Các trường hợp bị từ chối');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '5566778890', amount: 15000000, pinToken }, minh.accessToken);
        assert(r.status === 403 && r.body.error.code === 'FACE_REQUIRED', 'Trên 10 triệu cần xác thực khuôn mặt');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        // faceToken thật do /face/verify cấp sau khi so khớp ảnh; ở đây tự ký để kiểm tra nhánh không đủ số dư
        const faceToken = require('../src/utils/tokens').signAction({ typ: 'face', uid: String(minh.user.id) }, '5m');
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '5566778890', amount: 99000000, faceToken, pinToken }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'INSUFFICIENT_BALANCE', 'Không đủ số dư');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '1029384756', amount: 20000, pinToken }, minh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'SAME_ACCOUNT', 'Không tự chuyển cho mình');

        console.log('Chuyển liên ngân hàng');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', '/transfers', { bankCode: 'TCB', accountNo: '1903668899', amount: 50000, note: 'tra tien cafe', pinToken }, minh.accessToken);
        assert(r.status === 201 && r.body.transaction.channel === 'napas247', 'Chuyển sang Techcombank qua Napas 247');
        assert(r.body.transaction.category === 'Ăn uống', 'Tự phân loại danh mục theo nội dung');

        console.log('Lịch sử');
        r = await call('GET', '/transactions?limit=5', null, minh.accessToken);
        assert(r.body.items.length === 5 && r.body.hasMore, 'Phân trang lịch sử');
        r = await call('GET', `/transactions?limit=100&before=${r.body.nextBefore}`, null, minh.accessToken);
        assert(r.status === 200 && r.body.items.length > 0, 'Tải trang tiếp theo');
        r = await call('GET', '/transactions?direction=in&q=duy', null, minh.accessToken);
        assert(r.body.items.every((t) => t.direction === 'in'), 'Lọc tiền vào + tìm kiếm');
        r = await call('GET', '/transactions?from=2026-10-01&to=2026-10-31', null, minh.accessToken);
        assert(r.body.items.length > 0 && r.body.items.every((t) => t.createdAt.startsWith('2026-10') || t.createdAt.startsWith('2026-09-30')),
            'Lọc theo khoảng ngày');
        r = await call('PATCH', `/transactions/${txId}`, { category: 'Ăn uống' }, minh.accessToken);
        assert(r.body.category === 'Ăn uống' && r.body.categoryByUser, 'Sửa danh mục');
        r = await call('GET', `/transactions/${txId}`, null, duy.accessToken);
        assert(r.status === 404, 'Không xem được giao dịch của người khác');
        r = await call('GET', '/transactions/summary?month=2026-10', null, minh.accessToken);
        assert(r.body.totalOut > 0 && r.body.categories.length > 0, 'Thống kê theo tháng');

        console.log('Hạn mức');
        r = await call('GET', '/me/limits', null, minh.accessToken);
        assert(r.body.usedToday >= 123050, 'Tính hạn mức đã dùng hôm nay');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('PUT', '/me/limits', { daily: 300000000, pinToken }, minh.accessToken);
        assert(r.body.daily === 300000000, 'Đổi hạn mức ngày');

        console.log('Hoá đơn, nạp điện thoại, tiết kiệm');
        r = await call('GET', '/payments/bills/lookup?service=water&customerCode=TD2401837', null, minh.accessToken);
        assert(r.body.amount === 156000 && !r.body.paid, 'Tra hoá đơn nước');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        const billId = r.body.id;
        r = await call('POST', `/payments/bills/${billId}/pay`, { pinToken }, minh.accessToken);
        assert(r.status === 201 && r.body.bill.paid, 'Thanh toán hoá đơn');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', `/payments/bills/${billId}/pay`, { pinToken }, minh.accessToken);
        assert(r.status === 409, 'Không trả 1 hoá đơn 2 lần');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', '/payments/topup', { phone: '0987654321', amount: 100000, pinToken }, minh.accessToken);
        assert(r.status === 201 && r.body.price === 98000 && r.body.carrier === 'Viettel', 'Nạp điện thoại chiết khấu 2%');
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', '/savings', { months: 3, amount: 1000000, pinToken }, minh.accessToken);
        assert(r.status === 201 && r.body.savings.code.startsWith('TK-'), 'Mở sổ tiết kiệm');
        const sCode = r.body.savings.code;
        pinToken = (await call('POST', '/me/pin/verify', { pin: '135790' }, minh.accessToken)).body.pinToken;
        r = await call('POST', `/savings/${sCode}/close`, { pinToken }, minh.accessToken);
        assert(r.status === 200 && r.body.transaction.amount >= 1000000, 'Tất toán sổ tiết kiệm');

        console.log('Danh bạ');
        r = await call('POST', '/recipients', { bankCode: 'ACB', accountNo: '2468013579' }, minh.accessToken);
        assert(r.status === 201 && r.body.name === 'HOÀNG THU TRANG', 'Lưu người nhận, tên lấy từ hệ thống');
        r = await call('GET', '/recipients/recent', null, minh.accessToken);
        assert(r.body[0].accountNo === '1903668899', 'Người nhận gần đây');

        console.log('Mở tài khoản mới');
        const phone = '09' + String(Date.now()).slice(-8);
        const email = `test${Date.now()}@example.com`;
        r = await call('POST', '/auth/otp', { purpose: 'register', phone: '0901234567', email }, null);
        assert(r.status === 409, 'SĐT đã đăng ký thì không gửi OTP');
        r = await call('POST', '/auth/otp', { purpose: 'register', phone, email }, null);
        assert(r.status === 200 && r.body.otpId, 'Gửi OTP mở tài khoản');
        const otpId = r.body.otpId;
        r = await call('POST', '/auth/otp/verify', { otpId, code: '000000' });
        assert(r.status === 400, 'Sai OTP bị từ chối');
        r = await call('POST', '/auth/otp/verify', { otpId, code: await lastOtp(email) });
        assert(r.body.verifyToken, 'Đúng OTP nhận verifyToken');
        r = await call('POST', '/auth/register', {
            verifyToken: r.body.verifyToken, fullName: 'Nguyễn Văn Test', phone, email, password: 'Matkhau123', pin: '246813'
        });
        assert(r.status === 201 && r.body.account.balance === 10000000, 'Mở tài khoản, nhận quà 10 triệu');
        const fresh = r.body;
        pinToken = (await call('POST', '/me/pin/verify', { pin: '246813' }, fresh.accessToken)).body.pinToken;
        r = await call('POST', '/transfers', { bankCode: 'BAPP', accountNo: '1029384756', amount: 6000000, pinToken }, fresh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'E61', 'Chưa eKYC chỉ chuyển 5 triệu/ngày');
        // eKYC giờ gửi ảnh CCCD + chân dung để nhân viên duyệt (test đầy đủ ở scripts/full-test.js)
        r = await call('POST', '/me/ekyc', { idNumber: '079299001111', fullName: 'Nguyễn Văn Test', dob: '01/01/2000' }, fresh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'MISSING_IMAGES', 'eKYC bắt buộc gửi đủ ảnh');
        r = await call('GET', '/me/ekyc', null, fresh.accessToken);
        assert(r.status === 200 && r.body.ekycStatus === 'none', 'Xem trạng thái eKYC');

        console.log('Quên mật khẩu');
        r = await call('POST', '/auth/otp', { purpose: 'reset_password', phone, email: 'khac@example.com' });
        assert(r.status === 400, 'SĐT và email không khớp');
        r = await call('POST', '/auth/otp', { purpose: 'reset_password', phone, email });
        assert(r.status === 200, 'Gửi OTP đặt lại mật khẩu');
        const resetOtp = r.body.otpId;
        r = await call('POST', '/auth/otp', { purpose: 'reset_password', phone, email });
        assert(r.status === 429, 'Phải đợi 60 giây mới gửi lại mã');
        r = await call('POST', '/auth/otp/verify', { otpId: resetOtp, code: await lastOtp(email) });
        r = await call('POST', '/auth/password/reset', { verifyToken: r.body.verifyToken, newPassword: 'Matkhau123' });
        assert(r.status === 400 && r.body.error.code === 'PASSWORD_REUSED', 'Không dùng lại mật khẩu cũ');
        r = await call('POST', '/auth/otp/verify', { otpId: resetOtp, code: '000000' });
        assert(r.status === 400, 'OTP đã dùng không dùng lại được');

        console.log('Đổi email, đổi mật khẩu');
        const newEmail = `moi${Date.now()}@example.com`;
        r = await call('POST', '/me/otp', { purpose: 'change_email', newEmail }, fresh.accessToken);
        assert(r.status === 200, 'Gửi OTP tới email mới');
        r = await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(newEmail) });
        r = await call('PUT', '/me/email', { verifyToken: r.body.verifyToken }, fresh.accessToken);
        assert(r.body.email === newEmail, 'Đổi email');
        r = await call('POST', '/me/password/check', { password: 'sai123456' }, fresh.accessToken);
        assert(r.status === 400, 'Kiểm tra mật khẩu hiện tại');
        r = await call('POST', '/me/otp', { purpose: 'change_password' }, fresh.accessToken);
        r = await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(newEmail) });
        const pwToken = r.body.verifyToken;
        r = await call('PUT', '/me/password', { verifyToken: pwToken, currentPassword: 'Matkhau123', newPassword: 'MatKhauMoi456' }, fresh.accessToken);
        assert(r.body.ok, 'Đổi mật khẩu');
        r = await call('GET', '/home', null, fresh.accessToken);
        assert(r.status === 401, 'Đổi mật khẩu xong bị đăng xuất mọi thiết bị');
        r = await call('POST', '/auth/login', { phone, password: 'MatKhauMoi456' });
        assert(r.status === 200, 'Đăng nhập bằng mật khẩu mới');

        console.log('Đổi PIN, phiên đăng nhập, refresh, đăng xuất');
        fresh.accessToken = r.body.accessToken;
        r = await call('PUT', '/me/pin', { currentPin: '246813', newPin: '123456' }, fresh.accessToken);
        assert(r.status === 400 && r.body.error.code === 'WEAK_PIN', 'Chặn PIN yếu');
        r = await call('PUT', '/me/pin', { currentPin: '246813', newPin: '864209' }, fresh.accessToken);
        assert(r.body.ok, 'Đổi PIN');
        r = await call('GET', '/me/sessions', null, minh.accessToken);
        assert(r.body.length >= 1 && r.body.some((s) => s.current), 'Danh sách thiết bị');
        r = await call('POST', '/auth/refresh', { refreshToken: minh.refreshToken });
        assert(r.body.accessToken && r.body.refreshToken !== minh.refreshToken, 'Refresh token xoay vòng');
        const old = await call('POST', '/auth/refresh', { refreshToken: minh.refreshToken });
        assert(old.status === 401, 'Refresh token cũ hết hiệu lực');
        r = await call('POST', '/auth/logout', null, r.body.accessToken);
        assert(r.body.ok, 'Đăng xuất');
        r = await call('GET', '/home', null, minh.accessToken);
        assert(r.status === 401, 'Token của phiên đã đăng xuất bị chặn');

        // Để cuối cùng vì đổi mật khẩu xong tài khoản bị đăng xuất hết. Tài khoản mẫu đã eKYC nên phải có faceToken.
        // faceToken thật do /face/verify cấp sau khi so ảnh; ở đây tự ký bằng khoá của server để kiểm tra phần còn lại
        console.log('Đổi mật khẩu với tài khoản đã eKYC');
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'Bank@2026', deviceName: 'Test' });
        const nhi = r.body;
        r = await call('POST', '/me/otp', { purpose: 'change_password' }, nhi.accessToken);
        r = await call('POST', '/auth/otp/verify', { otpId: r.body.otpId, code: await lastOtp(nhi.user.email) });
        const nhiOtp = r.body.verifyToken;
        const change = { verifyToken: nhiOtp, currentPassword: 'Bank@2026', newPassword: 'MatKhauMoi789' };
        const sign = (uid) => require('../src/utils/tokens').signAction({ typ: 'face', uid: String(uid) }, '5m');
        r = await call('PUT', '/me/password', change, nhi.accessToken);
        assert(r.status === 403 && r.body.error.code === 'FACE_REQUIRED', 'Tài khoản đã eKYC đổi mật khẩu không có faceToken bị chặn');
        r = await call('PUT', '/me/password', { ...change, faceToken: sign(duy.user.id) }, nhi.accessToken);
        assert(r.status === 403 && r.body.error.code === 'FACE_REQUIRED', 'faceToken của người khác bị chặn');
        r = await call('GET', '/home', null, nhi.accessToken);
        assert(r.status === 200, 'Bị chặn thì mật khẩu và phiên đăng nhập giữ nguyên');
        const nhiFace = sign(nhi.user.id);
        r = await call('PUT', '/me/password', { ...change, currentPassword: 'sai-mat-khau1', faceToken: nhiFace }, nhi.accessToken);
        assert(r.status === 400 && r.body.error.code === 'WRONG_PASSWORD', 'Sai mật khẩu hiện tại');
        r = await call('PUT', '/me/password', { ...change, faceToken: nhiFace }, nhi.accessToken);
        assert(r.status === 200 && r.body.ok, 'Sai mật khẩu không làm mất faceToken, gửi lại đúng thì đổi được');
        r = await call('POST', '/auth/login', { phone: '0912345678', password: 'MatKhauMoi789' });
        assert(r.status === 200, 'Tài khoản đã eKYC đăng nhập bằng mật khẩu mới');

        console.log(`\nĐạt ${passed} kiểm tra.`);
    } catch (e) {
        console.error(e.message);
        console.error('--- log server ---\n' + logs.slice(-3000));
        process.exitCode = 1;
    } finally {
        server.kill();
    }
}

main();
