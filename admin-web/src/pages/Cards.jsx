import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { vnd, dateTime, ago, CARD, EKYC } from '../format.js';
import { Card, Loading, ErrorBox, Empty, StatusBadge, Badge, Button, Tabs, Pager, ReasonModal, FormModal, Note, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

function Appraise({ app, onClose, onDone }) {
    const cap = Math.min(100000000, app.income * 5);
    const suggested = Math.min(cap, Math.max(10000000, Math.floor((app.income * 2) / 10000000) * 10000000));
    const [decision, setDecision] = useState('approve');
    const [limit, setLimit] = useState(Math.min(app.requestedLimit, cap));
    const [note, setNote] = useState('');
    const [reason, setReason] = useState('');
    return (
        <FormModal title={'Tờ trình thẻ tín dụng · ' + app.fullName} confirmText="Trình phê duyệt" onClose={onClose}
            onSubmit={async () => {
                const r = await api(`/credit-applications/${app.id}/appraise`, { method: 'POST', body: { decision, limit, note, reason } });
                toast('Đã trình ' + r.approvalCode);
                onDone();
            }}>
            <p>Thu nhập khai báo <b>{vnd(app.income)}</b>/tháng · khách đề nghị <b>{vnd(app.requestedLimit)}</b>. Gợi ý (2 tháng thu nhập): <b>{vnd(suggested)}</b>; tối đa 5 tháng thu nhập: {vnd(cap)}.</p>
            <div className="choice">
                <label className={decision === 'approve' ? 'on' : ''}><input type="radio" checked={decision === 'approve'} onChange={() => setDecision('approve')} /> Đề xuất cấp thẻ</label>
                <label className={decision === 'reject' ? 'on' : ''}><input type="radio" checked={decision === 'reject'} onChange={() => setDecision('reject')} /> Đề xuất từ chối</label>
            </div>
            {decision === 'approve' ? (
                <label className="field"><span>Hạn mức đề xuất</span>
                    <select value={limit} onChange={(e) => setLimit(Number(e.target.value))}>
                        {[10, 20, 30, 40, 50, 60, 70, 80, 90, 100].filter((m) => m * 1000000 <= cap).map((m) => <option key={m} value={m * 1000000}>{m} triệu</option>)}
                    </select></label>
            ) : (
                <label className="field"><span>Lý do gửi cho khách hàng</span><textarea rows={2} value={reason} maxLength={300} onChange={(e) => setReason(e.target.value)} /></label>
            )}
            <label className="field"><span>Nhận xét thẩm định (nội bộ, ít nhất 10 ký tự)</span>
                <textarea rows={3} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} /></label>
        </FormModal>
    );
}

function Applications({ counts, onChanged }) {
    const [status, setStatus] = useState('pending');
    const [dialog, setDialog] = useState(null);
    const { data, error, loading, reload } = useLoad(() => api('/credit-applications?status=' + status), [status]);
    return (
        <Card title="Hồ sơ mở thẻ tín dụng">
            <Tabs value={status} onChange={setStatus} items={[['pending', 'Chờ quyết định', counts.credit], ['approved', 'Đã cấp thẻ'], ['rejected', 'Từ chối']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có hồ sơ</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã</th><th>Khách hàng</th><th>Định danh</th><th className="num">Thu nhập</th><th className="num">Đề nghị</th><th className="num">Được cấp</th><th>Gửi lúc</th>{status === 'pending' && <th />}</tr></thead>
                    <tbody>{data.items.map((a) => (
                        <tr key={a.id}>
                            <td className="mono">{a.code}</td><td><a href={'#/customers/' + a.userId}><b>{a.fullName}</b></a><div className="muted small">{a.phone}{a.job ? ' · ' + a.job : ''}</div></td>
                            <td><StatusBadge value={a.ekycStatus} labels={EKYC} /></td><td className="num">{vnd(a.income)}</td><td className="num">{vnd(a.requestedLimit)}</td>
                            <td className="num">{a.approvedLimit ? vnd(a.approvedLimit) : a.reason ? <span className="muted" title={a.reason}>Từ chối</span> : '—'}</td>
                            <td title={dateTime(a.createdAt)}>{ago(a.createdAt)}</td>
                            {status === 'pending' && <td className="actions">
                                {a.approvalCode ? <Badge tone="amber">Chờ phê duyệt · {a.approvalCode}</Badge>
                                    : can('credit.appraise') ? <Button small kind="primary" onClick={() => setDialog(a)}>Thẩm định</Button> : <Badge tone="blue">Chờ thẩm định</Badge>}
                            </td>}
                        </tr>
                    ))}</tbody>
                </table>
            )}
            {dialog && <Appraise app={dialog} onClose={() => setDialog(null)} onDone={() => { reload(); onChanged(); }} />}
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
        <Card title="Thẻ đang lưu hành" actions={
            <form className="search" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(q); }}>
                <Icon name="search" size={16} />
                <input placeholder="Tên, SĐT đầy đủ, số thẻ…" value={q} onChange={(e) => setQ(e.target.value)} />
            </form>
        }>
            <Note>Số thẻ luôn được che. Nhân viên không xem được số thẻ đầy đủ, mã CVV hay PIN của khách.</Note>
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
                                    {k.status === 'active' && can('cards.lock') && <Button small kind="danger" onClick={() => setDialog({ type: 'lock', card: k })}>Khoá</Button>}
                                    {k.status === 'locked' && can('cards.unlock') && <Button small onClick={() => setDialog({ type: 'unlock', card: k })}>Mở khoá</Button>}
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
                <ReasonModal title={'Mở khoá thẻ ' + dialog.card.numberMasked} confirmText="Mở khoá" danger={false} label="Căn cứ mở khoá" onClose={() => setDialog(null)}
                    presets={['Đã xác minh với chủ thẻ qua tổng đài', 'Chủ thẻ đến quầy xác nhận giao dịch', 'Đã thanh toán dư nợ quá hạn']}
                    onSubmit={async (reason) => { await api(`/cards/${dialog.card.id}/unlock`, { method: 'POST', body: { reason } }); toast('Đã mở khoá thẻ'); reload(); }} />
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
