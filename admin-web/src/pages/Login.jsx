import React, { useState } from 'react';
import { api, auth } from '../api.js';

export default function Login({ onLogin }) {
    const [username, setUsername] = useState('');
    const [password, setPassword] = useState('');
    const [error, setError] = useState('');
    const [busy, setBusy] = useState(false);

    const submit = async (e) => {
        e.preventDefault();
        setBusy(true);
        setError('');
        try {
            const r = await api('/auth/login', { method: 'POST', body: { username, password } });
            auth.set(r.token);
            onLogin(r.staff);
        } catch (err) {
            setError(err.message);
            setBusy(false);
        }
    };

    return (
        <div className="login">
            <div className="login-side">
                <div className="logo logo-lg">B</div>
                <h1>Banking App</h1>
                <p>Hệ thống quản trị dành cho nhân viên ngân hàng: duyệt hồ sơ eKYC, khoản vay, thẻ tín dụng và hỗ trợ khách hàng.</p>
            </div>
            <form className="login-box" onSubmit={submit}>
                <h2>Đăng nhập</h2>
                <p className="muted">Dùng tài khoản nhân viên được cấp</p>
                {error && <div className="alert alert-error">{error}</div>}
                <label className="field">
                    <span>Tên đăng nhập</span>
                    <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" autoFocus required />
                </label>
                <label className="field">
                    <span>Mật khẩu</span>
                    <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
                </label>
                <button className="btn btn-primary btn-block" disabled={busy}>{busy ? 'Đang đăng nhập…' : 'Đăng nhập'}</button>
                <p className="muted small">Mọi thao tác trên hệ thống đều được ghi nhật ký. Sai mật khẩu 5 lần tài khoản bị khoá 15 phút.</p>
            </form>
        </div>
    );
}
