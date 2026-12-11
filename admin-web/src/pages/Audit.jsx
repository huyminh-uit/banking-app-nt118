/**
 * Nhật ký kiểm toán: mọi thao tác của nhân viên trên web nội bộ (ai, làm gì, với đối tượng nào, lúc nào, từ IP nào,
 * giá trị trước và sau). Chỉ đọc; không có API nào sửa hay xoá nhật ký.
 * Mỗi dòng nhật ký chứa mã băm tính từ nội dung của nó cộng với mã băm của dòng liền trước, nên sửa hoặc xoá 1 dòng
 * bất kỳ trong CSDL sẽ làm đứt chuỗi từ dòng đó trở đi. Nút "Kiểm tra toàn vẹn" nhờ server tính lại cả chuỗi
 * (backend/src/admin/audit.js).
 */
import React, { useState } from 'react';
import { api, download } from '../api.js';
import { dateTime, ACTIONS, todayVN } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Button, Pager, Modal, Rows, Note, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

/**
 * Lọc theo từ khoá, loại thao tác, khoảng ngày; bấm 1 dòng để xem chi tiết (row). check là kết quả kiểm tra toàn vẹn:
 * { busy } khi đang chạy, sau đó là { ok, total } hoặc { ok: false, brokenAt, reason }.
 */
export default function Audit() {
    const [f, setF] = useState({ q: '', action: '', from: '', to: '' });
    const [query, setQuery] = useState(f);
    const [page, setPage] = useState(1);
    const [row, setRow] = useState(null);
    const [check, setCheck] = useState(null);
    const qs = Object.entries(query).filter(([, v]) => v).map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join('&');
    const { data, error, loading } = useLoad(() => api(`/audit-logs?limit=30&page=${page}&${qs}`), [page, qs]);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const verify = async () => {
        setCheck({ busy: true });
        try {
            setCheck(await api('/audit-logs/verify'));
        } catch (e) {
            setCheck(null);
            toast(e.message);
        }
    };
    return (
        <Card title="Nhật ký kiểm toán" actions={<>
            <Button small onClick={verify} disabled={check && check.busy}>{check && check.busy ? 'Đang kiểm tra…' : 'Kiểm tra toàn vẹn'}</Button>
            <Button small onClick={() => download('/audit-logs/export?' + qs, `nhat-ky-${todayVN()}.csv`).catch((e) => toast(e.message))}><Icon name="download" size={15} /> Xuất Excel (CSV)</Button>
        </>}>
            <Note>Nhật ký chỉ ghi thêm: cơ sở dữ liệu chặn sửa và xoá, mỗi dòng mang mã băm nối với dòng trước nên mọi thay đổi trái phép đều bị phát hiện khi kiểm tra toàn vẹn.</Note>
            {check && !check.busy && (check.ok
                ? <Note tone="ok">Chuỗi nhật ký nguyên vẹn: {check.total} dòng, không dòng nào bị sửa hay thiếu.</Note>
                : <Note tone="warn">PHÁT HIỆN SAI LỆCH tại dòng #{check.brokenAt}: {check.reason}. Cần báo ngay cho bộ phận tuân thủ.</Note>)}
            <form className="filters" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(f); }}>
                <input placeholder="Nhân viên, đối tượng, chi tiết…" value={f.q} onChange={set('q')} />
                <select value={f.action} onChange={set('action')}><option value="">Mọi thao tác</option>
                    {data && data.actions.map((a) => <option key={a} value={a}>{ACTIONS[a] || a}</option>)}</select>
                <input type="date" value={f.from} onChange={set('from')} title="Từ ngày" />
                <input type="date" value={f.to} onChange={set('to')} title="Đến ngày" />
                <Button kind="primary"><Icon name="search" size={15} /> Lọc</Button>
            </form>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty /> : data && (
                <>
                    <table className="table table-compact">
                        <thead><tr><th>#</th><th>Thời gian</th><th>Nhân viên</th><th>Thao tác</th><th>Đối tượng</th><th>Chi tiết</th><th>IP</th><th>Mã băm</th></tr></thead>
                        <tbody>{data.items.map((a) => (
                            <tr key={a.id} className="clickable" onClick={() => setRow(a)}>
                                <td>{a.id}</td><td>{dateTime(a.createdAt)}</td><td>{a.staffName || 'Hệ thống'}</td><td>{ACTIONS[a.action] || a.action}</td>
                                <td className="mono">{a.target || '—'}</td><td className="ellipsis" title={a.detail}>{a.detail || '—'}</td>
                                <td className="mono muted">{a.ip}</td><td className="mono muted">{a.hash}…</td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={30} onChange={setPage} />
                </>
            )}
            {row && (
                <Modal title={`Dòng nhật ký #${row.id}`} wide onClose={() => setRow(null)}>
                    <Rows items={[
                        ['Thời gian', dateTime(row.createdAt)], ['Nhân viên', row.staffName || 'Hệ thống'], ['Thao tác', `${ACTIONS[row.action] || row.action} (${row.action})`],
                        ['Đối tượng', row.target], ['Chi tiết', row.detail], ['Địa chỉ IP', row.ip],
                        row.before && ['Giá trị trước', <pre className="json">{JSON.stringify(row.before, null, 2)}</pre>],
                        row.after && ['Giá trị sau', <pre className="json">{JSON.stringify(row.after, null, 2)}</pre>]
                    ]} />
                </Modal>
            )}
        </Card>
    );
}
