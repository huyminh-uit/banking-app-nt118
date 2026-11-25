import React, { useState } from 'react';
import { api } from '../api.js';
import { money, dateTime, TX_TYPE } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Button, Pager, Badge, useLoad } from '../ui.jsx';

export default function Transactions() {
    const [form, setForm] = useState({ q: '', type: '', direction: '', from: '', to: '', min: '' });
    const [filter, setFilter] = useState(form);
    const [page, setPage] = useState(1);
    const qs = Object.entries(filter).filter(([, val]) => val).map(([k, val]) => `${k}=${encodeURIComponent(val)}`).join('&');
    const { data, error, loading } = useLoad(() => api(`/transactions?page=${page}&limit=30&${qs}`), [page, qs]);
    const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
    return (
        <Card title="Tra cứu giao dịch">
            <form className="filters" onSubmit={(e) => { e.preventDefault(); setPage(1); setFilter(form); }}>
                <input placeholder="Mã GD, nội dung, tên, số TK…" value={form.q} onChange={set('q')} />
                <select value={form.type} onChange={set('type')}>
                    <option value="">Mọi loại</option>
                    {Object.entries(TX_TYPE).map(([k, label]) => <option key={k} value={k}>{label}</option>)}
                </select>
                <select value={form.direction} onChange={set('direction')}>
                    <option value="">Vào & ra</option><option value="in">Tiền vào</option><option value="out">Tiền ra</option>
                </select>
                <input type="date" value={form.from} onChange={set('from')} title="Từ ngày" />
                <input type="date" value={form.to} onChange={set('to')} title="Đến ngày" />
                <input type="number" placeholder="Từ số tiền" value={form.min} onChange={set('min')} min="0" step="100000" />
                <Button kind="primary">Lọc</Button>
            </form>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có giao dịch phù hợp</Empty> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Thời gian</th><th>Mã GD</th><th>Tài khoản</th><th>Loại</th><th>Đối tác</th><th>Nội dung</th><th className="num">Số tiền</th></tr></thead>
                        <tbody>{data.items.map((t) => (
                            <tr key={t.id}>
                                <td>{dateTime(t.createdAt)}</td><td className="mono">{t.code}</td>
                                <td><a href={'#/customers/' + t.userId}>{t.fullName}</a><div className="muted small mono">{t.accountNo}</div></td>
                                <td>{TX_TYPE[t.type] || t.type}{t.faceVerified && <Badge tone="blue">Khuôn mặt</Badge>}</td>
                                <td>{t.counterpartyName || '—'}{t.counterpartyBank && t.counterpartyBank !== 'BAPP' && <div className="muted small">{t.counterpartyBank} {t.counterpartyAccount}</div>}</td>
                                <td className="ellipsis" title={t.note}>{t.note}</td>
                                <td className={'num ' + (t.direction === 'in' ? 'pos' : 'neg')}>{t.direction === 'in' ? '+' : '−'}{money(t.amount)}</td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={30} onChange={setPage} />
                </>
            )}
        </Card>
    );
}
