/**
 * Tra soát, khiếu nại: phiếu khách gửi từ app khi giao dịch có vấn đề (chuyển nhầm, bị trừ tiền mà chưa nhận dịch
 * vụ...). Nhân viên nhận phiếu, trao đổi với khách, rồi đóng phiếu với kết quả "đã giải quyết" hoặc "từ chối khiếu
 * nại".
 * Nếu phải trả lại tiền cho khách thì lập đề nghị hoàn tiền ngay trong phiếu. Hoàn tiền là việc đụng tới tiền nên
 * không làm trực tiếp: người khác duyệt ở Hàng chờ phê duyệt thì tiền mới về tài khoản khách, và mỗi phiếu chỉ hoàn
 * được 1 lần. Phía server: backend/src/admin/cases.js.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { go } from '../route.js';
import { vnd, money, dateTime, ago, remaining, CASE, APPROVAL, TX_TYPE } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Tabs, FormModal, ReasonModal, Note, toast, useLoad } from '../ui.jsx';

/** Nhãn thời hạn xử lý: "còn 5 giờ" hoặc "trễ 2 ngày" (đỏ). Phiếu đã đóng thì không tính hạn nữa. */
function Due({ c }) {
    if (c.status === 'resolved' || c.status === 'rejected') return <span className="muted">—</span>;
    return <Badge tone={c.overdue ? 'red' : 'gray'}>{remaining(c.dueAt)}</Badge>;
}

/**
 * Chi tiết phiếu: nội dung khiếu nại, giao dịch bị khiếu nại, dòng trao đổi, và các đề nghị hoàn tiền.
 * Ô trả lời có lựa chọn "ghi chú nội bộ": ghi chú nội bộ chỉ nhân viên thấy, còn trả lời thường thì khách đọc được
 * trong app. Gửi nhầm chế độ là khách đọc được ghi chú nội bộ, nên trên giao diện 2 loại hiện khác màu.
 * Đang có 1 đề nghị hoàn tiền chờ duyệt (pendingRefund) thì không lập thêm được.
 */
function Detail({ id }) {
    const { data: c, error, loading, reload } = useLoad(() => api('/cases/' + id), [id]);
    const [dialog, setDialog] = useState(null);
    const [text, setText] = useState('');
    const [internal, setInternal] = useState(false);
    const [refund, setRefund] = useState({ amount: '', note: '' });
    if (loading && !c) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const open = c.status === 'open' || c.status === 'processing';
    const pendingRefund = c.refunds.find((r) => r.status === 'pending');
    const send = async (e) => {
        e.preventDefault();
        if (!text.trim()) return;
        try {
            await api(`/cases/${id}/events`, { method: 'POST', body: { body: text, internal } });
            setText('');
            reload();
        } catch (err) {
            toast(err.message);
        }
    };
    const t = c.transaction;
    return (
        <>
            <a className="back" href="#/cases">‹ Danh sách phiếu tra soát</a>
            <Card title={`Phiếu ${c.code} · ${c.categoryName}`} actions={<>
                <StatusBadge value={c.status} labels={CASE} /><Due c={c} />
                {open && !c.assigneeId && <Button kind="primary" onClick={async () => { await api(`/cases/${id}/assign`, { method: 'POST', body: {} }); toast('Đã nhận phiếu'); reload(); }}>Nhận xử lý</Button>}
                {open && t && c.refundAmount === 0 && !pendingRefund && can('refund.request') && <Button onClick={() => { setRefund({ amount: String(t.amount), note: '' }); setDialog('refund'); }}>Đề nghị hoàn tiền</Button>}
                {open && <Button kind="danger" onClick={() => setDialog('reject')}>Từ chối khiếu nại</Button>}
                {open && <Button kind="primary" onClick={() => setDialog('resolve')}>Đóng phiếu</Button>}
            </>}>
                {pendingRefund && <Note>Đề nghị hoàn {vnd(pendingRefund.amount)} (<a href={'#/approvals/' + pendingRefund.id}>{pendingRefund.code}</a>) đang chờ {pendingRefund.levelName} phê duyệt. Chưa thể đóng phiếu.</Note>}
                {c.refundAmount > 0 && <Note>Đã hoàn {vnd(c.refundAmount)} vào tài khoản khách.</Note>}
                <div className="grid-2">
                    <Rows items={[
                        ['Khách hàng', <a href={'#/customers/' + c.userId}>{c.fullName}</a>], ['Số điện thoại', <span className="mono">{c.phone}</span>],
                        ['Nội dung khiếu nại', c.description], ['Tiếp nhận lúc', dateTime(c.createdAt)], ['Hạn xử lý', dateTime(c.dueAt)],
                        ['Người xử lý', c.assigneeName || 'Chưa có ai nhận'], c.resolution && ['Kết quả', c.resolution]
                    ]} />
                    {t ? <Rows items={[
                        ['Giao dịch', <span className="mono">{t.code}</span>], ['Thời gian', dateTime(t.createdAt)], ['Loại', TX_TYPE[t.type] || t.type],
                        ['Số tiền', <b>{t.direction === 'in' ? '+' : '−'}{money(t.amount)} ₫</b>], ['Từ tài khoản', <span className="mono">{t.accountNo}</span>],
                        ['Đối ứng', `${t.counterpartyName || '—'} · ${t.counterpartyAccount || ''} ${t.counterpartyBank || ''}`], ['Nội dung', t.note],
                        ['Xác thực khuôn mặt', t.faceVerified ? 'Có' : 'Không']
                    ]} /> : <Empty>Phiếu không gắn giao dịch</Empty>}
                </div>
            </Card>
            <Card title="Trao đổi và nhật ký xử lý">
                <ul className="timeline">{c.events.map((e) => (
                    <li key={e.id} className={e.internal ? 'tl-internal' : e.actor === 'customer' ? 'tl-customer' : ''}>
                        <div>{e.body}</div>
                        <span className="muted small">{e.actor === 'customer' ? 'Khách hàng' : e.staffName || 'Hệ thống'} · {dateTime(e.createdAt)}{e.internal && ' · nội bộ, khách không thấy'}</span>
                    </li>
                ))}</ul>
                {open && (
                    <form className="composer composer-flat" onSubmit={send}>
                        <textarea rows={2} value={text} maxLength={1000} placeholder={internal ? 'Ghi chú nội bộ…' : 'Trả lời khách hàng…'} onChange={(e) => setText(e.target.value)} />
                        <div className="composer-side">
                            <label className="check"><input type="checkbox" checked={internal} onChange={(e) => setInternal(e.target.checked)} /> Ghi chú nội bộ</label>
                            <Button kind="primary">{internal ? 'Lưu ghi chú' : 'Gửi cho khách'}</Button>
                        </div>
                    </form>
                )}
            </Card>
            {c.refunds.length > 0 && (
                <Card title="Đề nghị hoàn tiền">
                    <table className="table table-compact"><thead><tr><th>Mã</th><th className="num">Số tiền</th><th>Người lập</th><th>Căn cứ</th><th>Trạng thái</th><th>Người duyệt</th></tr></thead>
                        <tbody>{c.refunds.map((r) => <tr key={r.id}><td><a className="mono" href={'#/approvals/' + r.id}>{r.code}</a></td><td className="num">{vnd(r.amount)}</td>
                            <td>{r.makerName}</td><td className="wrap">{r.makerNote}</td><td><StatusBadge value={r.status} labels={APPROVAL} /></td><td>{r.checkerName || '—'}</td></tr>)}</tbody></table>
                </Card>
            )}
            {dialog === 'refund' && (
                <FormModal title="Đề nghị hoàn tiền" confirmText="Trình phê duyệt" onClose={() => setDialog(null)}
                    onSubmit={async () => { const r = await api(`/cases/${id}/refund`, { method: 'POST', body: { amount: Number(refund.amount), note: refund.note } }); toast('Đã trình ' + r.approvalCode); reload(); }}>
                    <Note>Tiền chỉ được hoàn sau khi cấp trên chấp thuận. Tối đa bằng giá trị giao dịch: {vnd(t.amount)}.</Note>
                    <label className="field"><span>Số tiền hoàn (VND)</span>
                        <input type="number" min="1000" max={t.amount} value={refund.amount} onChange={(e) => setRefund({ ...refund, amount: e.target.value })} /></label>
                    <label className="field"><span>Căn cứ hoàn tiền (ít nhất 10 ký tự)</span>
                        <textarea rows={3} value={refund.note} maxLength={500} onChange={(e) => setRefund({ ...refund, note: e.target.value })} /></label>
                </FormModal>
            )}
            {dialog === 'resolve' && (
                <ReasonModal title="Đóng phiếu tra soát" confirmText="Đóng phiếu" danger={false} label="Kết quả xử lý (gửi cho khách)" onClose={() => setDialog(null)}
                    onSubmit={async (resolution) => { await api(`/cases/${id}/resolve`, { method: 'POST', body: { resolution } }); toast('Đã đóng phiếu'); reload(); }} />
            )}
            {dialog === 'reject' && (
                <ReasonModal title="Từ chối khiếu nại" confirmText="Từ chối" label="Lý do (gửi cho khách)" onClose={() => setDialog(null)}
                    presets={['Giao dịch đã thực hiện đúng theo lệnh của khách hàng', 'Người nhận đã nhận đủ tiền, hệ thống ghi nhận thành công', 'Không đủ căn cứ để xử lý theo yêu cầu']}
                    onSubmit={async (resolution) => { await api(`/cases/${id}/reject`, { method: 'POST', body: { resolution } }); toast('Đã từ chối khiếu nại'); reload(); }} />
            )}
        </>
    );
}

/**
 * Danh sách phiếu. Thẻ "Đang xử lý" (active) gộp cả phiếu mới và phiếu đang làm, nên gọi API với status rỗng. Tick
 * "của tôi" để chỉ xem phiếu mình đã nhận.
 */
function List({ counts }) {
    const [status, setStatus] = useState('active');
    const [mine, setMine] = useState(false);
    const { data, error, loading } = useLoad(() => api(`/cases?status=${status === 'active' ? '' : status}${mine ? '&mine=1' : ''}`), [status, mine]);
    return (
        <Card title="Phiếu tra soát, khiếu nại" actions={<label className="check"><input type="checkbox" checked={mine} onChange={(e) => setMine(e.target.checked)} /> Chỉ phiếu tôi xử lý</label>}>
            <Tabs value={status} onChange={setStatus} items={[['active', 'Đang mở', counts.cases], ['resolved', 'Đã giải quyết'], ['rejected', 'Từ chối'], ['all', 'Tất cả']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có phiếu</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã phiếu</th><th>Khách hàng</th><th>Vấn đề</th><th>Giao dịch</th><th className="num">Giá trị</th><th>Trạng thái</th><th>Hạn xử lý</th><th>Người xử lý</th><th>Tiếp nhận</th></tr></thead>
                    <tbody>{data.items.map((c) => (
                        <tr key={c.id} className="clickable" onClick={() => go('cases/' + c.id)}>
                            <td className="mono">{c.code}</td><td><b>{c.fullName}</b></td><td>{c.categoryName}</td><td className="mono">{c.txCode || '—'}</td>
                            <td className="num">{c.txAmount ? money(c.txAmount) : '—'}</td><td><StatusBadge value={c.status} labels={CASE} /></td><td><Due c={c} /></td>
                            <td>{c.assigneeName || <span className="muted">Chưa nhận</span>}</td><td title={dateTime(c.createdAt)}>{ago(c.createdAt)}</td>
                        </tr>
                    ))}</tbody>
                </table>
            )}
        </Card>
    );
}

/** #/cases là danh sách, #/cases/3 là phiếu 3. */
export default function Cases({ param, counts }) {
    return param ? <Detail id={param} /> : <List counts={counts} />;
}
