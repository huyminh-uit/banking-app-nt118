import React, { useState } from 'react';
import { api } from '../api.js';
import { dateTime, ACTIONS } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Badge, Button, Pager, Modal, toast, useLoad } from '../ui.jsx';

function NewStaff({ onClose, onDone }) {
    const [f, setF] = useState({ username: '', fullName: '', role: 'staff', password: '' });
    const [error, setError] = useState(null);
    const [busy, setBusy] = useState(false);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    return (
        <Modal title="Thêm nhân viên" onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind="primary" disabled={busy} onClick={async () => {
                setBusy(true);
                try {
                    await api('/staff', { method: 'POST', body: f });
                    onDone();
                    onClose();
                } catch (e) {
                    setError(e);
                    setBusy(false);
                }
            }}>Tạo tài khoản</Button>
        </>}>
            <ErrorBox error={error} />
            <label className="field"><span>Họ tên</span><input value={f.fullName} onChange={set('fullName')} /></label>
            <label className="field"><span>Tên đăng nhập</span><input value={f.username} onChange={set('username')} placeholder="vd: lan.nv" /></label>
            <label className="field"><span>Vai trò</span>
                <select value={f.role} onChange={set('role')}><option value="staff">Nhân viên (duyệt hồ sơ, hỗ trợ khách)</option><option value="admin">Quản trị viên</option></select>
            </label>
            <label className="field"><span>Mật khẩu tạm (ít nhất 8 ký tự, có chữ và số)</span><input type="password" value={f.password} onChange={set('password')} /></label>
        </Modal>
    );
}

function ChangePassword({ onClose }) {
    const [f, setF] = useState({ currentPassword: '', newPassword: '' });
    const [error, setError] = useState(null);
    return (
        <Modal title="Đổi mật khẩu của tôi" onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind="primary" onClick={async () => {
                try {
                    await api('/me/password', { method: 'PUT', body: f });
                    toast('Đã đổi mật khẩu');
                    onClose();
                } catch (e) {
                    setError(e);
                }
            }}>Lưu</Button>
        </>}>
            <ErrorBox error={error} />
            <label className="field"><span>Mật khẩu hiện tại</span><input type="password" value={f.currentPassword} onChange={(e) => setF({ ...f, currentPassword: e.target.value })} /></label>
            <label className="field"><span>Mật khẩu mới</span><input type="password" value={f.newPassword} onChange={(e) => setF({ ...f, newPassword: e.target.value })} /></label>
        </Modal>
    );
}

function StaffList({ me }) {
    const { data, error, loading, reload } = useLoad(() => api('/staff'));
    const [adding, setAdding] = useState(false);
    const toggle = async (s) => {
        try {
            await api('/staff/' + s.id, { method: 'PATCH', body: { active: !s.active } });
            toast(s.active ? 'Đã vô hiệu hoá' : 'Đã kích hoạt lại');
            reload();
        } catch (e) {
            toast(e.message);
        }
    };
    return (
        <Card title="Tài khoản nhân viên" actions={<Button kind="primary" onClick={() => setAdding(true)}>+ Thêm nhân viên</Button>}>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && (
                <table className="table">
                    <thead><tr><th>Họ tên</th><th>Tên đăng nhập</th><th>Vai trò</th><th>Đăng nhập gần nhất</th><th>Trạng thái</th><th /></tr></thead>
                    <tbody>{data.items.map((s) => (
                        <tr key={s.id}>
                            <td><b>{s.fullName}</b></td><td className="mono">{s.username}</td>
                            <td>{s.role === 'admin' ? <Badge tone="blue">Quản trị viên</Badge> : <Badge>Nhân viên</Badge>}</td>
                            <td>{dateTime(s.lastLoginAt)}</td><td>{s.active ? <Badge tone="green">Hoạt động</Badge> : <Badge tone="red">Vô hiệu</Badge>}</td>
                            <td className="actions">{s.id !== me.id && <Button small onClick={() => toggle(s)}>{s.active ? 'Vô hiệu hoá' : 'Kích hoạt'}</Button>}</td>
                        </tr>
                    ))}</tbody>
                </table>
            )}
            {adding && <NewStaff onClose={() => setAdding(false)} onDone={() => { toast('Đã tạo tài khoản nhân viên'); reload(); }} />}
        </Card>
    );
}

function Audit() {
    const [page, setPage] = useState(1);
    const { data, error, loading } = useLoad(() => api('/audit-logs?limit=30&page=' + page), [page]);
    return (
        <Card title="Nhật ký thao tác">
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty /> : data && (
                <>
                    <table className="table table-compact">
                        <thead><tr><th>Thời gian</th><th>Nhân viên</th><th>Thao tác</th><th>Đối tượng</th><th>Chi tiết</th><th>IP</th></tr></thead>
                        <tbody>{data.items.map((a) => (
                            <tr key={a.id}><td>{dateTime(a.createdAt)}</td><td>{a.staffName}</td><td>{ACTIONS[a.action] || a.action}</td>
                                <td className="mono">{a.target || '—'}</td><td className="ellipsis" title={a.detail}>{a.detail || '—'}</td><td className="mono muted">{a.ip}</td></tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={30} onChange={setPage} />
                </>
            )}
        </Card>
    );
}

export default function Staff({ staff }) {
    const [pw, setPw] = useState(false);
    return (
        <>
            <div className="toolbar"><Button onClick={() => setPw(true)}>Đổi mật khẩu của tôi</Button></div>
            {staff.role === 'admin' && <StaffList me={staff} />}
            <Audit />
            {pw && <ChangePassword onClose={() => setPw(false)} />}
        </>
    );
}
