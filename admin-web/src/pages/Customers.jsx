import React, { useState } from 'react';
import { api } from '../api.js';
import { go } from '../route.js';
import { vnd, money, dateTime, date, EKYC, LOAN, CARD, TX_TYPE } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Pager, ReasonModal, Confirm, Tabs, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

function List() {
    const [q, setQ] = useState('');
    const [query, setQuery] = useState('');
    const [status, setStatus] = useState('');
    const [page, setPage] = useState(1);
    const { data, error, loading } = useLoad(
        () => api(`/customers?page=${page}&q=${encodeURIComponent(query)}${status ? '&status=' + status : ''}`), [page, query, status]);
    return (
        <Card title="Danh sách khách hàng" actions={
            <form className="search" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(q); }}>
                <Icon name="search" size={16} />
                <input placeholder="Tên, SĐT, số tài khoản, CCCD…" value={q} onChange={(e) => setQ(e.target.value)} />
                <select value={status} onChange={(e) => { setPage(1); setStatus(e.target.value); }}>
                    <option value="">Tất cả</option>
                    <option value="active">Đang hoạt động</option>
                    <option value="locked">Đang khoá</option>
                </select>
            </form>
        }>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không tìm thấy khách hàng</Empty> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Khách hàng</th><th>Số tài khoản</th><th className="num">Số dư</th><th>eKYC</th><th>Trạng thái</th><th>Ngày mở</th></tr></thead>
                        <tbody>
                            {data.items.map((c) => (
                                <tr key={c.id} className="clickable" onClick={() => go('customers/' + c.id)}>
                                    <td><b>{c.fullName}</b><div className="muted small">{c.phone} · {c.email}</div></td>
                                    <td className="mono">{c.accountNo}</td>
                                    <td className="num">{vnd(c.balance)}</td>
                                    <td><StatusBadge value={c.ekycStatus} labels={EKYC} /></td>
                                    <td>{c.status === 'locked' ? <Badge tone="red">Đang khoá</Badge> : <Badge tone="green">Hoạt động</Badge>}</td>
                                    <td>{date(c.createdAt)}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                    <Pager page={page} total={data.total} onChange={setPage} />
                </>
            )}
        </Card>
    );
}

function Detail({ id }) {
    const { data: c, error, loading, reload } = useLoad(() => api('/customers/' + id), [id]);
    const [tab, setTab] = useState('tx');
    const [dialog, setDialog] = useState(null);
    if (loading && !c) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    return (
        <>
            <a className="back" href="#/customers">‹ Danh sách khách hàng</a>
            <div className="grid-2 grid-2-wide">
                <Card title={c.fullName} actions={c.status === 'locked'
                    ? <Button kind="primary" onClick={() => setDialog('unlock')}>Mở khoá tài khoản</Button>
                    : <Button kind="danger" onClick={() => setDialog('lock')}>Khoá tài khoản</Button>}>
                    {c.status === 'locked' && <div className="alert alert-error">Đang khoá: {c.lockReason}</div>}
                    <Rows items={[
                        ['Số tài khoản', <span className="mono">{c.accountNo}</span>], ['Số dư', <b>{vnd(c.balance)}</b>],
                        ['Số điện thoại', c.phone], ['Email', c.email], ['Ngày sinh', date(c.dob)], ['Giới tính', c.gender],
                        ['Số CCCD', c.idNumber], ['Ngày cấp', date(c.idIssued)], ['Địa chỉ', c.address],
                        ['eKYC', <StatusBadge value={c.ekycStatus} labels={EKYC} />], ['Khuôn mặt mẫu', c.hasFace ? 'Đã có' : 'Chưa có'],
                        ['Hạn mức/ngày', vnd(c.dailyLimit)], ['Ngày mở tài khoản', dateTime(c.createdAt)]
                    ]} />
                </Card>
                <Card title="Sản phẩm đang dùng">
                    <h4 className="sub">Thẻ</h4>
                    {c.cards.length === 0 ? <Empty /> : c.cards.map((k) => (
                        <div key={k.id} className="line"><span>{k.name} <span className="mono muted">{k.numberMasked}</span></span><StatusBadge value={k.status} labels={CARD} /></div>
                    ))}
                    <h4 className="sub">Khoản vay</h4>
                    {c.loans.length === 0 ? <Empty /> : c.loans.map((l) => (
                        <div key={l.code} className="line"><span>{l.code} · {vnd(l.amount)} · {l.months} tháng</span><StatusBadge value={l.status} labels={LOAN} /></div>
                    ))}
                    <h4 className="sub">Tiết kiệm</h4>
                    {c.savings.length === 0 ? <Empty /> : c.savings.map((s) => (
                        <div key={s.code} className="line"><span>{s.code} · {vnd(s.amount)} · {s.months} tháng · {s.rate}%</span><Badge tone={s.status === 'open' ? 'green' : 'gray'}>{s.status === 'open' ? 'Đang gửi' : 'Đã tất toán'}</Badge></div>
                    ))}
                    <h4 className="sub">Ví liên kết</h4>
                    {c.wallets.filter((w) => w.status === 'linked').length === 0 ? <Empty /> : c.wallets.filter((w) => w.status === 'linked').map((w) => (
                        <div key={w.wallet} className="line"><span>{w.wallet} · hạn mức {vnd(w.daily_limit)}/ngày</span><Badge tone={w.enabled ? 'green' : 'gray'}>{w.enabled ? 'Bật' : 'Tạm khoá'}</Badge></div>
                    ))}
                </Card>
            </div>
            <Card>
                <Tabs value={tab} onChange={setTab} items={[['tx', 'Giao dịch gần đây'], ['sessions', 'Thiết bị đăng nhập'], ['ekyc', 'Lịch sử eKYC']]} />
                {tab === 'tx' && (c.transactions.length === 0 ? <Empty /> : (
                    <table className="table">
                        <thead><tr><th>Thời gian</th><th>Mã GD</th><th>Loại</th><th>Đối tác</th><th>Nội dung</th><th className="num">Số tiền</th><th className="num">Số dư sau</th></tr></thead>
                        <tbody>{c.transactions.map((t) => (
                            <tr key={t.id}>
                                <td>{dateTime(t.createdAt)}</td><td className="mono">{t.code}</td><td>{TX_TYPE[t.type] || t.type}</td>
                                <td>{t.counterpartyName || '—'}</td><td className="ellipsis">{t.note}</td>
                                <td className={'num ' + (t.direction === 'in' ? 'pos' : 'neg')}>{t.direction === 'in' ? '+' : '−'}{money(t.amount)}</td>
                                <td className="num">{money(t.balanceAfter)}</td>
                            </tr>
                        ))}</tbody>
                    </table>
                ))}
                {tab === 'sessions' && (
                    <table className="table">
                        <thead><tr><th>Thiết bị</th><th>IP</th><th>Đăng nhập lúc</th><th>Dùng gần nhất</th><th>Trạng thái</th></tr></thead>
                        <tbody>{c.sessions.map((s) => (
                            <tr key={s.id}><td>{s.device_name}</td><td className="mono">{s.ip}</td><td>{dateTime(s.created_at)}</td><td>{dateTime(s.last_used_at)}</td>
                                <td>{s.revoked_at ? <Badge>Đã đăng xuất</Badge> : <Badge tone="green">Đang đăng nhập</Badge>}</td></tr>
                        ))}</tbody>
                    </table>
                )}
                {tab === 'ekyc' && (c.ekyc.length === 0 ? <Empty>Khách chưa gửi hồ sơ eKYC</Empty> : (
                    <table className="table">
                        <thead><tr><th>Mã hồ sơ</th><th>Gửi lúc</th><th>Trạng thái</th><th>Lý do</th><th>Xử lý lúc</th></tr></thead>
                        <tbody>{c.ekyc.map((e) => (
                            <tr key={e.id} className="clickable" onClick={() => go('ekyc/' + e.id)}><td>#{e.id}</td><td>{dateTime(e.created_at)}</td>
                                <td><StatusBadge value={e.status} labels={EKYC} /></td><td>{e.reason || '—'}</td><td>{dateTime(e.reviewed_at)}</td></tr>
                        ))}</tbody>
                    </table>
                ))}
            </Card>
            {dialog === 'lock' && (
                <ReasonModal title={'Khoá tài khoản ' + c.fullName} confirmText="Khoá tài khoản" onClose={() => setDialog(null)}
                    presets={['Khách báo mất điện thoại', 'Nghi ngờ gian lận', 'Theo yêu cầu cơ quan chức năng']}
                    onSubmit={async (reason) => { await api(`/customers/${id}/lock`, { method: 'POST', body: { reason } }); toast('Đã khoá tài khoản, khách bị đăng xuất khỏi mọi thiết bị'); reload(); }} />
            )}
            {dialog === 'unlock' && (
                <Confirm title="Mở khoá tài khoản" message={`Mở khoá tài khoản của ${c.fullName}? Khách sẽ đăng nhập lại được ngay.`} confirmText="Mở khoá"
                    onClose={() => setDialog(null)} onConfirm={async () => { await api(`/customers/${id}/unlock`, { method: 'POST', body: {} }); toast('Đã mở khoá tài khoản'); reload(); }} />
            )}
        </>
    );
}

export default function Customers({ param }) {
    return param ? <Detail id={param} /> : <List />;
}
