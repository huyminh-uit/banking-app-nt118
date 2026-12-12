/**
 * Màn đăng nhập của nhân viên. Không phải 1 lần gọi API mà là chuỗi bước do server dẫn: sau mỗi bước server trả về 1
 * ticket (vé tạm, sống ngắn) và next = bước kế tiếp; token phiên thật chỉ được cấp ở bước cuối, sau khi nhập đúng mã
 * 2 bước.
 *   login    → nhập tên đăng nhập + mật khẩu
 *   password → buộc đổi mật khẩu (lần đầu dùng mật khẩu được cấp, hoặc mật khẩu quá 90 ngày)
 *   enroll   → lần đầu: quét QR để gắn app Authenticator, rồi nhập mã
 *   totp     → các lần sau: nhập mã 6 số
 * Phía server là backend/src/admin/staffAuth.js.
 */
import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { api, auth } from '../api.js';
import { ErrorBox, CatMark } from '../ui.jsx';

/**
 * Quy tắc mật khẩu hiện dưới ô nhập. Chỉ là chữ hướng dẫn; kiểm tra thật nằm ở server, đổi quy tắc thì phải sửa cả 2
 * nơi.
 */
const RULES = 'Từ 10 ký tự, có chữ hoa, chữ thường, số và ký tự đặc biệt; không chứa tên đăng nhập; không trùng 3 mật khẩu gần nhất.';

/**
 * notice là lý do bị đưa về đây (phiên hết hạn, tự đăng xuất...), App truyền vào để hiện phía trên ô nhập.
 * Mấy hàm bên trong:
 * - advance(r): nhận câu trả lời của 1 bước, cất ticket, chuyển sang bước r.next. Nếu bước tới là enroll thì gọi luôn
 * /auth/totp/setup lấy khoá bí mật và vẽ mã QR ngay trên trình duyệt (thư viện qrcode), khoá không đi qua dịch vụ nào
 * bên ngoài.
 * - run(fn): bọc phần chung của các nút gửi (chặn tải lại trang, khoá nút, hiện lỗi). Ticket hết hạn giữa chừng
 * (TICKET_EXPIRED) thì quay về bước đầu.
 * - doTotp dùng chung cho cả enroll và totp, vì với server cả hai đều là "nhập đúng mã thì cho vào".
 */
export default function Login({ onLogin, notice }) {
    const [step, setStep] = useState('login');      // login | password | enroll | totp
    const [ticket, setTicket] = useState(null);
    const [reason, setReason] = useState(null);
    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const [newPass, setNewPass] = useState('');
    const [newPass2, setNewPass2] = useState('');
    const [code, setCode] = useState('');
    const [setup, setSetup] = useState(null);       // { secret, qr }
    const [error, setError] = useState(null);
    const [busy, setBusy] = useState(false);

    const advance = async (r) => {
        setTicket(r.ticket);
        setReason(r.reason || null);
        setError(null);
        if (r.next === 'enroll') {
            const s = await api('/auth/totp/setup', { method: 'POST', body: { ticket: r.ticket } });
            setSetup({ secret: s.secret, qr: await QRCode.toDataURL(s.otpauthUrl, { margin: 1, width: 200 }) });
        }
        setStep(r.next);
    };

    const run = (fn) => async (e) => {
        e.preventDefault();
        setBusy(true);
        setError(null);
        try {
            await fn();
        } catch (err) {
            setError(err);
            if (err.code === 'TICKET_EXPIRED') setStep('login');
        } finally {
            setBusy(false);
        }
    };

    const doLogin = run(async () => advance(await api('/auth/login', { method: 'POST', body: { username, password } })));
    const doPassword = run(async () => {
        if (newPass !== newPass2) throw new Error('Hai lần nhập mật khẩu mới chưa giống nhau');
        await advance(await api('/auth/password', { method: 'POST', body: { ticket, newPassword: newPass } }));
    });
    const doTotp = run(async () => {
        const r = await api('/auth/totp', { method: 'POST', body: { ticket, code } });
        auth.set(r.token);
        onLogin({ ...r.staff, permissions: r.permissions, idleMinutes: r.idleMinutes });
    });

    useEffect(() => { setCode(''); }, [step]);

    return (
        <div className="login">
            <div className="login-side">
                <div className="logo logo-lg"><CatMark pink /></div>
                <h1>Banking App</h1>
                <p>Hệ thống vận hành nội bộ: định danh khách hàng, thẩm định và phê duyệt tín dụng, quản lý thẻ, tra soát, giám sát giao dịch.</p>
                <ul className="login-points">
                    <li>Đăng nhập 2 bước, mỗi người một phiên, tự đăng xuất sau 15 phút không thao tác</li>
                    <li>Phân quyền theo chức danh, nghiệp vụ rủi ro phải qua 2 người</li>
                    <li>Mọi thao tác đều được ghi nhật ký và không thể sửa xoá</li>
                </ul>
            </div>
            <div className="login-box">
                {step === 'login' && (
                    <form onSubmit={doLogin}>
                        <h2>Đăng nhập</h2>
                        <p className="muted">Bước 1/2 · Tài khoản do quản trị hệ thống cấp</p>
                        {notice && <div className="note note-warn">{notice}</div>}
                        <ErrorBox error={error} />
                        <label className="field"><span>Tên đăng nhập</span>
                            <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" autoFocus required /></label>
                        <label className="field"><span>Mật khẩu</span>
                            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required /></label>
                        <button className="btn btn-primary btn-block" disabled={busy}>{busy ? 'Đang kiểm tra…' : 'Tiếp tục'}</button>
                    </form>
                )}
                {step === 'password' && (
                    <form onSubmit={doPassword}>
                        <h2>Đặt mật khẩu mới</h2>
                        <p className="muted">{reason === 'expired' ? 'Mật khẩu đã quá 90 ngày, cần đổi trước khi tiếp tục.' : 'Bạn đang dùng mật khẩu tạm, cần đặt mật khẩu của riêng mình.'}</p>
                        <ErrorBox error={error} />
                        <label className="field"><span>Mật khẩu mới</span>
                            <input type="password" value={newPass} onChange={(e) => setNewPass(e.target.value)} autoComplete="new-password" autoFocus required /></label>
                        <label className="field"><span>Nhập lại mật khẩu mới</span>
                            <input type="password" value={newPass2} onChange={(e) => setNewPass2(e.target.value)} autoComplete="new-password" required /></label>
                        <p className="muted small">{RULES}</p>
                        <button className="btn btn-primary btn-block" disabled={busy}>{busy ? 'Đang lưu…' : 'Lưu và tiếp tục'}</button>
                    </form>
                )}
                {step === 'enroll' && setup && (
                    <form onSubmit={doTotp}>
                        <h2>Bật xác thực 2 bước</h2>
                        <p className="muted">Làm 1 lần. Mở Google Authenticator hoặc Microsoft Authenticator trên điện thoại, chọn thêm tài khoản rồi quét mã dưới đây.</p>
                        <ErrorBox error={error} />
                        <div className="qr">
                            <img src={setup.qr} alt="Mã QR thiết lập xác thực 2 bước" width="200" height="200" />
                            <div>
                                <span className="muted small">Không quét được? Nhập khoá này vào app:</span>
                                <code>{setup.secret.match(/.{1,4}/g).join(' ')}</code>
                            </div>
                        </div>
                        <label className="field"><span>Mã 6 số đang hiện trên app</span>
                            <input className="code" inputMode="numeric" maxLength={6} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} autoFocus required /></label>
                        <button className="btn btn-primary btn-block" disabled={busy || code.length !== 6}>{busy ? 'Đang kiểm tra…' : 'Xác nhận và đăng nhập'}</button>
                    </form>
                )}
                {step === 'totp' && (
                    <form onSubmit={doTotp}>
                        <h2>Mã xác thực</h2>
                        <p className="muted">Bước 2/2 · Nhập mã 6 số trên app Authenticator</p>
                        <ErrorBox error={error} />
                        <label className="field"><span>Mã 6 số</span>
                            <input className="code" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={code}
                                onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} autoFocus required /></label>
                        <button className="btn btn-primary btn-block" disabled={busy || code.length !== 6}>{busy ? 'Đang kiểm tra…' : 'Đăng nhập'}</button>
                        <p className="muted small">Mất điện thoại hoặc đổi máy: liên hệ quản trị hệ thống để đặt lại xác thực 2 bước.</p>
                    </form>
                )}
                {step !== 'login' && <button className="link" onClick={() => { setStep('login'); setPassword(''); setError(null); }}>‹ Quay lại đăng nhập</button>}
            </div>
        </div>
    );
}
