/**
 * Tài khoản nhân viên (chỉ quản trị hệ thống): tạo tài khoản, đổi chức danh, vô hiệu hoá, cấp lại mật khẩu, đặt lại
 * xác thực 2 bước; kèm lịch sử đăng nhập và ma trận phân quyền.
 * Không ai tự đăng ký được tài khoản nội bộ: quản trị tạo, hệ thống sinh mật khẩu tạm, người dùng buộc đổi ở lần đăng
 * nhập đầu (xem Login.jsx).
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { dateTime, LOGIN_RESULT } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Badge, Button, Pager, Modal, FormModal, Confirm, Tabs, Note, toast, useLoad } from '../ui.jsx';

/**
 * Hộp hiện mật khẩu tạm ngay sau khi tạo / cấp lại. Chỉ hiện đúng lần này: server chỉ lưu bản băm nên đóng hộp rồi là
 * không ai xem lại được, quên thì phải cấp lại cái mới.
 */
function TempPassword({ info, onClose }) {
    return (
        <Modal title="Mật khẩu tạm" onClose={onClose} footer={<Button kind="primary" onClick={onClose}>Đã ghi lại</Button>}>
            <p>Tài khoản <b className="mono">{info.username}</b></p>
            <div className="secret">{info.password}</div>
            <Note tone="warn">Mật khẩu này chỉ hiện 1 lần. Hãy trao trực tiếp cho nhân viên; lần đăng nhập đầu họ phải đặt mật khẩu riêng và bật xác thực 2 bước.</Note>
        </Modal>
    );
}

/** Hộp tạo nhân viên. Chọn chức danh nào thì liệt kê luôn các quyền của chức danh đó bên dưới để khỏi cấp nhầm. */
function NewStaff({ roles, onClose, onDone }) {
    const [f, setF] = useState({ username: '', fullName: '', email: '', role: 'cskh' });
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const role = roles.find((r) => r.key === f.role);
    return (
        <FormModal title="Cấp tài khoản nhân viên" confirmText="Tạo tài khoản" onClose={onClose}
            onSubmit={async () => onDone(await api('/staff', { method: 'POST', body: f }))}>
            <label className="field"><span>Họ tên</span><input value={f.fullName} onChange={set('fullName')} autoFocus /></label>
            <label className="field"><span>Tên đăng nhập</span><input value={f.username} onChange={set('username')} placeholder="vd: lan.nt" /></label>
            <label className="field"><span>Email công việc (không bắt buộc)</span><input type="email" value={f.email} onChange={set('email')} /></label>
            <label className="field"><span>Chức danh</span>
                <select value={f.role} onChange={set('role')}>{roles.map((r) => <option key={r.key} value={r.key}>{r.name}</option>)}</select></label>
            {role && <p className="muted small">Chức danh này có {role.permissions.length} quyền: {role.permissions.join(', ')}</p>}
        </FormModal>
    );
}

/**
 * Bảng nhân viên và các thao tác quản trị. act(fn, msg) gom phần lặp lại của các thao tác (gọi API, báo thành công,
 * tải lại bảng, có lỗi thì báo lỗi).
 * Cấp lại mật khẩu và đặt lại 2 bước là 2 việc khác nhau: quên mật khẩu thì cấp lại mật khẩu; mất / đổi điện thoại
 * thì đặt lại 2 bước, lần đăng nhập sau người đó quét QR lại từ đầu.
 */
function StaffList({ me }) {
    const { data, error, loading, reload } = useLoad(() => api('/staff'));
    const roles = useLoad(() => api('/roles'));
    const [dialog, setDialog] = useState(null);
    const [temp, setTemp] = useState(null);
    const act = async (fn, msg) => {
        try {
            await fn();
            toast(msg);
            reload();
        } catch (e) {
            toast(e.message);
        }
    };
    return (
        <Card title="Tài khoản nhân viên" actions={<Button kind="primary" onClick={() => setDialog({ type: 'new' })}>+ Cấp tài khoản</Button>}>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && (
                <table className="table">
                    <thead><tr><th>Họ tên</th><th>Tên đăng nhập</th><th>Chức danh</th><th>Xác thực 2 bước</th><th>Đăng nhập gần nhất</th><th>Trạng thái</th><th /></tr></thead>
                    <tbody>{data.items.map((s) => (
                        <tr key={s.id}>
                            <td><b>{s.fullName}</b>{s.online && <Badge tone="green">Đang trực tuyến</Badge>}</td><td className="mono">{s.username}</td>
                            <td>{s.id === me.id ? s.roleName : (
                                <select className="select-sm" value={s.role} onChange={(e) => setDialog({ type: 'role', staff: s, role: e.target.value })}>
                                    {(roles.data ? roles.data.roles : []).map((r) => <option key={r.key} value={r.key}>{r.name}</option>)}
                                </select>
                            )}</td>
                            <td>{s.totpEnabled ? <Badge tone="green">Đã bật</Badge> : <Badge tone="amber">Chưa bật</Badge>}</td>
                            <td>{dateTime(s.lastLoginAt)}</td>
                            <td>{!s.active ? <Badge tone="red">Vô hiệu</Badge> : s.lockedUntil ? <Badge tone="red">Khoá do nhập sai</Badge>
                                : s.mustChangePassword ? <Badge tone="amber">Chờ đổi mật khẩu tạm</Badge> : <Badge tone="green">Hoạt động</Badge>}</td>
                            <td className="actions">{s.id !== me.id && <>
                                <Button small onClick={() => setDialog({ type: 'password', staff: s })}>Cấp lại mật khẩu</Button>
                                {s.totpEnabled && <Button small onClick={() => setDialog({ type: '2fa', staff: s })}>Đặt lại 2 bước</Button>}
                                <Button small kind={s.active ? 'danger' : 'default'} onClick={() => setDialog({ type: 'active', staff: s })}>{s.active ? 'Vô hiệu hoá' : 'Kích hoạt'}</Button>
                            </>}</td>
                        </tr>
                    ))}</tbody>
                </table>
            )}
            {dialog && dialog.type === 'new' && roles.data && <NewStaff roles={roles.data.roles} onClose={() => setDialog(null)}
                onDone={(s) => { setTemp({ username: s.username, password: s.tempPassword }); reload(); }} />}
            {dialog && dialog.type === 'role' && <Confirm title="Đổi chức danh" confirmText="Đổi chức danh" onClose={() => setDialog(null)}
                message={<>Đổi chức danh của <b>{dialog.staff.fullName}</b> thành <b>{roles.data.roles.find((r) => r.key === dialog.role).name}</b>? Quyền mới có hiệu lực ngay, phiên đang mở của người này sẽ kết thúc.</>}
                onConfirm={() => act(() => api('/staff/' + dialog.staff.id, { method: 'PATCH', body: { role: dialog.role } }), 'Đã đổi chức danh')} />}
            {dialog && dialog.type === 'active' && <Confirm title={dialog.staff.active ? 'Vô hiệu hoá tài khoản' : 'Kích hoạt lại tài khoản'} kind={dialog.staff.active ? 'danger' : 'primary'}
                confirmText={dialog.staff.active ? 'Vô hiệu hoá' : 'Kích hoạt'} onClose={() => setDialog(null)}
                message={dialog.staff.active ? <>Vô hiệu hoá <b>{dialog.staff.fullName}</b>? Người này bị đăng xuất ngay và không đăng nhập lại được. Dùng khi nhân viên nghỉ việc hoặc chuyển bộ phận.</> : <>Kích hoạt lại tài khoản <b>{dialog.staff.fullName}</b>?</>}
                onConfirm={() => act(() => api('/staff/' + dialog.staff.id, { method: 'PATCH', body: { active: !dialog.staff.active } }), dialog.staff.active ? 'Đã vô hiệu hoá' : 'Đã kích hoạt')} />}
            {dialog && dialog.type === 'password' && <Confirm title="Cấp lại mật khẩu" confirmText="Cấp mật khẩu tạm" onClose={() => setDialog(null)}
                message={<>Cấp mật khẩu tạm mới cho <b>{dialog.staff.fullName}</b>? Mật khẩu cũ hết hiệu lực, tài khoản được gỡ khoá, phiên đang mở kết thúc.</>}
                onConfirm={async () => { const r = await api(`/staff/${dialog.staff.id}/reset-password`, { method: 'POST', body: {} }); setTemp({ username: dialog.staff.username, password: r.tempPassword }); reload(); }} />}
            {dialog && dialog.type === '2fa' && <Confirm title="Đặt lại xác thực 2 bước" confirmText="Đặt lại" kind="danger" onClose={() => setDialog(null)}
                message={<>Chỉ làm khi đã xác minh đúng là <b>{dialog.staff.fullName}</b> mất hoặc đổi điện thoại. Lần đăng nhập sau người này phải quét mã mới.</>}
                onConfirm={() => act(() => api(`/staff/${dialog.staff.id}/reset-2fa`, { method: 'POST', body: {} }), 'Đã đặt lại xác thực 2 bước')} />}
            {temp && <TempPassword info={temp} onClose={() => setTemp(null)} />}
        </Card>
    );
}

/**
 * Lịch sử đăng nhập của mọi nhân viên, cả lần thành công lẫn thất bại; lọc riêng các lần thất bại để soi dấu hiệu dò
 * mật khẩu.
 */
function Logins() {
    const [page, setPage] = useState(1);
    const [failed, setFailed] = useState(false);
    const { data, error, loading } = useLoad(() => api(`/logins?limit=50&page=${page}${failed ? '&failed=1' : ''}`), [page, failed]);
    return (
        <Card title="Lịch sử đăng nhập" actions={<label className="check"><input type="checkbox" checked={failed} onChange={(e) => { setFailed(e.target.checked); setPage(1); }} /> Chỉ lần thất bại</label>}>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty /> : data && (
                <>
                    <table className="table table-compact">
                        <thead><tr><th>Thời gian</th><th>Tên đăng nhập</th><th>Nhân viên</th><th>Kết quả</th><th>IP</th><th>Trình duyệt</th></tr></thead>
                        <tbody>{data.items.map((l) => (
                            <tr key={l.id}><td>{dateTime(l.createdAt)}</td><td className="mono">{l.username}</td><td>{l.fullName || '—'}</td>
                                <td><Badge tone={l.result === 'ok' ? 'green' : 'red'}>{LOGIN_RESULT[l.result] || l.result}</Badge></td>
                                <td className="mono">{l.ip}</td><td className="ellipsis muted" title={l.userAgent}>{l.userAgent}</td></tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={50} onChange={setPage} />
                </>
            )}
        </Card>
    );
}

/**
 * Ma trận phân quyền: hàng là quyền, cột là chức danh. Vẽ từ GET /roles nên luôn đúng với cấu hình thật trong
 * backend/src/admin/rbac.js, không phải bảng gõ tay.
 */
function Matrix() {
    const { data, error, loading } = useLoad(() => api('/roles'));
    if (loading && !data) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const perms = [...new Set(data.roles.flatMap((r) => r.permissions))].sort();
    return (
        <Card title="Ma trận phân quyền">
            <Note>Quyền gắn cố định theo chức danh và chỉ thay đổi khi nâng cấp hệ thống. Người lập (xxx.request, xxx.appraise, xxx.propose) và người duyệt (approvals.decide) luôn là 2 chức danh khác nhau.</Note>
            <div className="scroll-x">
                <table className="table table-compact matrix">
                    <thead><tr><th>Quyền</th>{data.roles.map((r) => <th key={r.key}>{r.name}</th>)}</tr></thead>
                    <tbody>{perms.map((p) => <tr key={p}><td className="mono">{p}</td>{data.roles.map((r) => <td key={r.key} className="center">{r.permissions.includes(p) ? '●' : ''}</td>)}</tr>)}</tbody>
                </table>
            </div>
        </Card>
    );
}

/**
 * Người có quyền staff.manage thấy đủ 3 thẻ; người chỉ có quyền xem lịch sử đăng nhập (logins.view) thì không có thẻ
 * Tài khoản.
 */
export default function Staff({ staff }) {
    const manage = can('staff.manage');
    const [tab, setTab] = useState(manage ? 'staff' : 'logins');
    const items = [manage && ['staff', 'Tài khoản'], ['logins', 'Lịch sử đăng nhập'], ['matrix', 'Ma trận phân quyền']].filter(Boolean);
    return (
        <>
            <Tabs value={tab} onChange={setTab} items={items} />
            {tab === 'staff' ? <StaffList me={staff} /> : tab === 'logins' ? <Logins /> : <Matrix />}
        </>
    );
}
