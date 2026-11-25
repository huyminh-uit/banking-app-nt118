import React, { useState } from 'react';
import { api } from '../api.js';
import { go } from '../route.js';
import { vnd, money, dateTime, date, ago, LOAN, EKYC } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Tabs, ReasonModal, Confirm, toast, useLoad } from '../ui.jsx';

const PRODUCT = { consumer: 'Vay tiêu dùng tín chấp', business: 'Vay vốn kinh doanh' };
const METHOD = { declining: 'Dư nợ giảm dần', equal: 'Trả đều hằng tháng' };

function Detail({ id }) {
    const { data: l, error, loading, reload } = useLoad(() => api('/loans/' + id), [id]);
    const [dialog, setDialog] = useState(null);
    if (loading && !l) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const dti = l.debtToIncome;
    return (
        <>
            <a className="back" href="#/loans">‹ Danh sách khoản vay</a>
            <div className="grid-2 grid-2-wide">
                <Card title={`Hồ sơ ${l.code}`} actions={l.status === 'pending' && <>
                    <Button kind="danger" onClick={() => setDialog('reject')}>Từ chối</Button>
                    <Button kind="primary" onClick={() => setDialog('approve')}>Duyệt & giải ngân</Button>
                </>}>
                    <Rows items={[
                        ['Trạng thái', <StatusBadge value={l.status} labels={LOAN} />], ['Sản phẩm', PRODUCT[l.product]],
                        ['Số tiền vay', <b>{vnd(l.amount)}</b>], ['Kỳ hạn', l.months + ' tháng'], ['Lãi suất', l.rate + '%/năm'],
                        ['Cách trả', METHOD[l.method]], ['Mục đích', l.purpose], ['Tài sản đảm bảo', l.collateral || 'Tín chấp'],
                        ['Gửi lúc', dateTime(l.createdAt)], l.disbursedAt && ['Giải ngân lúc', dateTime(l.disbursedAt)],
                        l.status === 'active' && ['Dư nợ gốc còn lại', <b>{vnd(l.remainingPrincipal)}</b>],
                        l.status === 'active' && ['Đã trả', `${l.paidPeriods}/${l.months} kỳ`],
                        l.next && ['Kỳ tiếp theo', `${date(l.next.dueDate)} · ${vnd(l.next.total)}${l.overdue ? ' (quá hạn)' : ''}`],
                        l.reason && ['Lý do từ chối', l.reason]
                    ]} />
                </Card>
                <Card title="Thông tin thẩm định">
                    <Rows items={[
                        ['Khách hàng', <a href={'#/customers/' + l.userId}>{l.fullName}</a>], ['Số điện thoại', l.phone], ['Tài khoản nhận', l.accountNo],
                        ['eKYC', <StatusBadge value={l.ekycStatus} labels={EKYC} />], ['Khách hàng từ', date(l.customerSince)],
                        ['Thu nhập khai báo', l.income ? vnd(l.income) + '/tháng' : '—'], ['Nghề nghiệp', l.job],
                        ['Trả kỳ đầu', vnd(l.firstPayment)],
                        ['Tỷ lệ trả nợ / thu nhập', dti === null ? '—' : <Badge tone={dti > 0.5 ? 'red' : dti > 0.35 ? 'amber' : 'green'}>{Math.round(dti * 100)}%</Badge>],
                        ['Khoản vay khác đang có', `${l.otherLoans.active} khoản · dư nợ ${vnd(l.otherLoans.outstanding)}`],
                        l.business && ['Hộ kinh doanh', `${l.business.name} (${l.business.field})`],
                        l.business && ['Mã số thuế', l.business.taxCode], l.business && ['Doanh thu/tháng', vnd(l.business.revenue)]
                    ]} />
                    {dti !== null && dti > 0.5 && <div className="alert alert-warn">Tiền trả nợ vượt 50% thu nhập, cần cân nhắc khi duyệt.</div>}
                </Card>
            </div>
            <Card title="Lịch trả nợ">
                <table className="table table-compact">
                    <thead><tr><th>Kỳ</th><th>Ngày trả</th><th className="num">Gốc</th><th className="num">Lãi</th><th className="num">Tổng trả</th><th>Tình trạng</th></tr></thead>
                    <tbody>{l.schedule.map((r) => (
                        <tr key={r.index}><td>{r.index}</td><td>{r.dueDate ? date(r.dueDate) : 'Sau giải ngân'}</td><td className="num">{money(r.principal)}</td>
                            <td className="num">{money(r.interest)}</td><td className="num"><b>{money(r.total)}</b></td>
                            <td>{r.paid ? <Badge tone="green">Đã trả</Badge> : <span className="muted">—</span>}</td></tr>
                    ))}</tbody>
                </table>
            </Card>
            {dialog === 'approve' && (
                <Confirm title="Duyệt và giải ngân" confirmText="Giải ngân" onClose={() => setDialog(null)}
                    message={<>Giải ngân <b>{vnd(l.amount)}</b> vào tài khoản <b>{l.accountNo}</b> của {l.fullName}? Tiền vào tài khoản ngay và bắt đầu tính lịch trả nợ.</>}
                    onConfirm={async () => { await api(`/loans/${id}/approve`, { method: 'POST', body: {} }); toast('Đã giải ngân khoản vay'); reload(); }} />
            )}
            {dialog === 'reject' && (
                <ReasonModal title="Từ chối hồ sơ vay" confirmText="Từ chối" label="Lý do (khách sẽ nhận được)" onClose={() => setDialog(null)}
                    presets={['Thu nhập chưa đủ để trả nợ', 'Thông tin thu nhập chưa có chứng từ', 'Đang có khoản vay quá hạn', 'Hồ sơ kinh doanh chưa đầy đủ']}
                    onSubmit={async (reason) => { await api(`/loans/${id}/reject`, { method: 'POST', body: { reason } }); toast('Đã từ chối hồ sơ vay'); reload(); }} />
            )}
        </>
    );
}

function List({ counts }) {
    const [status, setStatus] = useState('pending');
    const { data, error, loading } = useLoad(() => api('/loans?status=' + status), [status]);
    return (
        <Card>
            <Tabs value={status} onChange={setStatus} items={[['pending', 'Chờ duyệt', counts.loans], ['active', 'Đang vay'], ['closed', 'Đã tất toán'], ['rejected', 'Từ chối'], ['cancelled', 'Khách huỷ']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có hồ sơ</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã hồ sơ</th><th>Khách hàng</th><th>Sản phẩm</th><th className="num">Số tiền</th><th>Kỳ hạn</th>
                        {status === 'active' ? <><th className="num">Dư nợ</th><th>Kỳ tới</th></> : <th>Gửi lúc</th>}</tr></thead>
                    <tbody>{data.items.map((l) => (
                        <tr key={l.id} className="clickable" onClick={() => go('loans/' + l.id)}>
                            <td className="mono">{l.code}</td><td><b>{l.fullName}</b><div className="muted small">{l.phone}</div></td>
                            <td>{PRODUCT[l.product]}</td><td className="num">{vnd(l.amount)}</td><td>{l.months} tháng · {l.rate}%</td>
                            {status === 'active'
                                ? <><td className="num">{vnd(l.remainingPrincipal)}</td><td>{l.next ? <>{date(l.next.dueDate)} {l.overdue && <Badge tone="red">Quá hạn</Badge>}</> : '—'}</td></>
                                : <td title={dateTime(l.createdAt)}>{ago(l.createdAt)}</td>}
                        </tr>
                    ))}</tbody>
                </table>
            )}
        </Card>
    );
}

export default function Loans({ param, counts }) {
    return param ? <Detail id={param} /> : <List counts={counts} />;
}
