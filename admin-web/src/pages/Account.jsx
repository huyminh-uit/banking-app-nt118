/**
 * Trang "Tài khoản của tôi": thông tin, danh sách quyền của người đang đăng nhập, và đổi mật khẩu (PUT /me/password).
 * Ai cũng vào được, không cần quyền riêng.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { dateTime, date } from '../format.js';
import { Card, Rows, Badge, Button, ErrorBox, toast } from '../ui.jsx';

/**
 * staff là thông tin App đã lấy từ /me lúc đăng nhập, trang này không gọi lại. Hai lần nhập mật khẩu mới được so ngay
 * ở trình duyệt; các quy tắc còn lại (độ dài, không trùng mật khẩu cũ...) server kiểm tra và trả lỗi về.
 */
export default function Account({ staff }) {
    const [f, setF] = useState({ currentPassword: '', newPassword: '', again: '' });
    const [error, setError] = useState(null);
    const [busy, setBusy] = useState(false);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async (e) => {
        e.preventDefault();
        setError(null);
        if (f.newPassword !== f.again) return setError(new Error('Hai lần nhập mật khẩu mới chưa giống nhau'));
        setBusy(true);
        try {
            await api('/me/password', { method: 'PUT', body: { currentPassword: f.currentPassword, newPassword: f.newPassword } });
            toast('Đã đổi mật khẩu');
            setF({ currentPassword: '', newPassword: '', again: '' });
        } catch (err) {
            setError(err);
        } finally {
            setBusy(false);
        }
        return null;
    };
    return (
        <div className="grid-2">
            <Card title="Thông tin tài khoản">
                <Rows items={[
                    ['Họ tên', <b>{staff.fullName}</b>], ['Tên đăng nhập', <span className="mono">{staff.username}</span>], ['Chức danh', staff.roleName],
                    ['Xác thực 2 bước', <Badge tone="green">Đang bật</Badge>], ['Đăng nhập gần nhất', dateTime(staff.lastLoginAt)],
                    ['Mật khẩu đổi lúc', dateTime(staff.passwordChangedAt)], ['Mật khẩu hết hạn', staff.passwordExpiresAt ? date(staff.passwordExpiresAt) : '—'],
                    ['Tự đăng xuất sau', (staff.idleMinutes || 15) + ' phút không thao tác']
                ]} />
                <h4 className="sub">Quyền của tôi</h4>
                <div className="chips">{(staff.permissions || []).map((p) => <span key={p} className="chip chip-static mono">{p}</span>)}</div>
            </Card>
            <Card title="Đổi mật khẩu">
                <form onSubmit={submit}>
                    <ErrorBox error={error} />
                    <label className="field"><span>Mật khẩu hiện tại</span><input type="password" autoComplete="current-password" value={f.currentPassword} onChange={set('currentPassword')} required /></label>
                    <label className="field"><span>Mật khẩu mới</span><input type="password" autoComplete="new-password" value={f.newPassword} onChange={set('newPassword')} required /></label>
                    <label className="field"><span>Nhập lại mật khẩu mới</span><input type="password" autoComplete="new-password" value={f.again} onChange={set('again')} required /></label>
                    <p className="muted small">Từ 10 ký tự, có chữ hoa, chữ thường, số và ký tự đặc biệt; không chứa tên đăng nhập; không trùng 3 mật khẩu gần nhất.</p>
                    <Button kind="primary" disabled={busy}>{busy ? 'Đang lưu…' : 'Đổi mật khẩu'}</Button>
                </form>
            </Card>
        </div>
    );
}
