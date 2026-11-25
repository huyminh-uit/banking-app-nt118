import React, { useState } from 'react';
import { api } from '../api.js';
import { vnd, dateTime, ago, CARD, EKYC } from '../format.js';
import { Card, Loading, ErrorBox, Empty, StatusBadge, Badge, Button, Tabs, Pager, ReasonModal, Confirm, Modal, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

function ApproveCredit({ app, onClose, onDone }) {
    const [limit, setLimit] = useState(app.requestedLimit);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const suggested = Math.min(100000000, Math.max(10000000, Math.floor((app.income * 2) / 10000000) * 10000000));
    return (
        <Modal title={'Duyệt thẻ tín dụng – ' + app.fullName} onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind="primary" disabled={busy} onClick={async () => {
                setBusy(true);
                try {
                    await api(`/credit-applications/${app.id}/approve`, { method: 'POST', body: { limit } });
                    onDone();
                    onClose();
                } catch (e) {
                    setError(e);
                    setBusy(false);
                }
            }}>{busy ? 'Đang xử lý…' : 'Duyệt & phát hành thẻ'}</Button>
        </>}>
            <ErrorBox error={error} />
            <p>Thu nhập khai báo <b>{vnd(app.income)}</b>/tháng · khách đề nghị <b>{vnd(app.requestedLimit)}</b>. Gợi ý theo quy định (2 tháng thu nhập): <b>{vnd(suggested)}</b>.</p>
            <label className="field">
                <span>Hạn mức phê duyệt</span>
                <select value={limit} onChange={(e) => setLimit(Number(e.target.value))}>
                    {[10, 20, 30, 40, 50, 60, 70, 80, 90, 100].map((m) => <option key={m} value={m * 1000000}>{m} triệu</option>)}
                </select>
            </label>
        </Modal>
    );
}

function Applications({ counts, onChanged }) {
    const [status, setStatus] = useState('pending');
    const [dialog, setDialog] = useState(null);
    const { data, error, loading, reload } = useLoad(() => api('/credit-applications?status=' + status), [status]);
    return (
        <Card title="Hồ sơ mở thẻ tín dụng">
            <Tabs value={status} onChange={setStatus} items={[['pending', 'Chờ duyệt', counts.credit], ['approved', 'Đã duyệt'], ['rejected', 'Từ chối']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có hồ sơ</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã</th><th>Khách hàng</th><th>eKYC</th><th className="num">Thu nhập</th><th className="num">Đề nghị</th><th className="num">Phê duyệt</th><th>Gửi lúc</th>{status === 'pending' && <th />}</tr></thead>
                    <tbody>{data.items.map((a) => (
                        <tr key={a.id}>
                            <td className="mono">{a.code}</td><td><a href={'#/customers/' + a.userId}><b>{a.fullName}</b></a><div className="muted small">{a.phone}{a.job ? ' · ' + a.job : ''}</div></td>
                            <td><StatusBadge value={a.ekycStatus} labels={EKYC} /></td><td className="num">{vnd(a.income)}</td><td className="num">{vnd(a.requestedLimit)}</td>
                            <td className="num">{a.approvedLimit ? vnd(a.approvedLimit) : a.reason ? <span className="muted" title={a.reason}>Từ chối</span> : '—'}</td>
                            <td title={dateTime(a.createdAt)}>{ago(a.createdAt)}</td>
                            {status === 'pending' && <td className="actions">
                                <Button small kind="danger" onClick={() => setDialog({ type: 'reject', app: a })}>Từ chối</Button>
                                <Button small kind="primary" onClick={() => setDialog({ type: 'approve', app: a })}>Duyệt</Button>
                            </td>}
                        </tr>
                    ))}</tbody>
                </table>
            )}
            {dialog && dialog.type === 'approve' && <ApproveCredit app={dialog.app} onClose={() => setDialog(null)} onDone={() => { toast('Đã duyệt, thẻ Platinum đã phát hành'); reload(); onChanged(); }} />}
            {dialog && dialog.type === 'reject' && (
                <ReasonModal title="Từ chối hồ sơ thẻ tín dụng" confirmText="Từ chối" onClose={() => setDialog(null)}
                    presets={['Thu nhập chưa đủ điều kiện', 'Có nợ xấu trên hệ thống CIC', 'Thông tin chưa xác minh được']}
                    onSubmit={async (reason) => { await api(`/credit-applications/${dialog.app.id}/reject`, { method: 'POST', body: { reason } }); toast('Đã từ chối hồ sơ'); reload(); }} />
            )}
        </Card>
    );
}

function AllCards({ version }) {
    const [q, setQ] = useState('');
    const [query, setQuery] = useState('');
    const [page, setPage] = useState(1);
    const [dialog, setDialog] = useState(null);
    const { data, error, loading, reload } = useLoad(() => api(`/cards?page=${page}&q=${encodeURIComponent(query)}`), [page, query, version]);
    return (
        <Card title="Thẻ đang phát hành" actions={
            <form className="search" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(q); }}>
                <Icon name="search" size={16} />
                <input placeholder="Tên, SĐT, số thẻ…" value={q} onChange={(e) => setQ(e.target.value)} />
            </form>
        }>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty /> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Số thẻ</th><th>Loại thẻ</th><th>Chủ thẻ</th><th>Hiệu lực</th><th className="num">Hạn mức tín dụng</th><th>Trạng thái</th><th /></tr></thead>
                        <tbody>{data.items.map((k) => (
                            <tr key={k.id}>
                                <td className="mono">{k.numberMasked}</td><td>{k.name}{!k.physical && <span className="muted small"> · phi vật lý</span>}</td>
                                <td><a href={'#/customers/' + k.userId}>{k.fullName}</a></td><td>{k.expiry}</td>
                                <td className="num">{k.credit ? vnd(k.creditLimit) : '—'}</td>
                                <td><StatusBadge value={k.status} labels={CARD} />{k.lockedBy === 'bank' && <Badge tone="red">NH khoá</Badge>}</td>
                                <td className="actions">
                                    {k.status === 'active' && <Button small kind="danger" onClick={() => setDialog({ type: 'lock', card: k })}>Khoá</Button>}
                                    {k.status === 'locked' && <Button small onClick={() => setDialog({ type: 'unlock', card: k })}>Mở khoá</Button>}
                                </td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} onChange={setPage} />
                </>
            )}
            {dialog && dialog.type === 'lock' && (
                <ReasonModal title={'Khoá thẻ ' + dialog.card.numberMasked} confirmText="Khoá thẻ" onClose={() => setDialog(null)}
                    presets={['Nghi ngờ giao dịch gian lận', 'Khách gọi tổng đài báo mất thẻ', 'Thẻ tín dụng quá hạn thanh toán']}
                    onSubmit={async (reason) => { await api(`/cards/${dialog.card.id}/lock`, { method: 'POST', body: { reason } }); toast('Đã khoá thẻ'); reload(); }} />
            )}
            {dialog && dialog.type === 'unlock' && (
                <Confirm title="Mở khoá thẻ" message={`Mở khoá thẻ ${dialog.card.numberMasked} của ${dialog.card.fullName}?`} confirmText="Mở khoá" onClose={() => setDialog(null)}
                    onConfirm={async () => { await api(`/cards/${dialog.card.id}/unlock`, { method: 'POST', body: {} }); toast('Đã mở khoá thẻ'); reload(); }} />
            )}
        </Card>
    );
}

export default function Cards({ counts }) {
    const [version, setVersion] = useState(0);
    return (
        <>
            <Applications counts={counts} onChanged={() => setVersion((x) => x + 1)} />
            <AllCards version={version} />
        </>
    );
}
