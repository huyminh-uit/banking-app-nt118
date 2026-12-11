/**
 * Tra cứu giao dịch toàn hệ thống theo từ khoá, loại, chiều tiền, khoảng ngày, số tiền tối thiểu; xuất kết quả ra
 * CSV. Chỉ xem, không sửa được gì ở trang này (giao dịch đã ghi sổ thì không sửa, sai thì xử lý bằng hoàn tiền qua
 * phiếu tra soát).
 */
import React, { useState } from 'react';
import { api, download } from '../api.js';
import { money, vnd, dateTime, TX_TYPE, todayVN } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Button, Pager, Badge, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

/**
 * f là các ô lọc đang gõ, query là bộ lọc đã bấm Tìm. qs ghép các ô có giá trị thành chuỗi tham số, dùng chung cho cả
 * tải danh sách lẫn xuất CSV nên file xuất ra luôn đúng với cái đang lọc trên màn hình. Mỗi lần xuất server ghi 1
 * dòng EXPORT_TRANSACTIONS vào nhật ký.
 */
export default function Transactions() {
    const [f, setF] = useState({ q: '', type: '', direction: '', from: '', to: '', min: '' });
    const [query, setQuery] = useState(f);
    const [page, setPage] = useState(1);
    const qs = Object.entries(query).filter(([, v]) => v).map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join('&');
    const { data, error, loading } = useLoad(() => api(`/transactions?page=${page}&limit=30&${qs}`), [page, qs]);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const exportCsv = async () => {
        try {
            await download('/transactions/export?' + qs, `giao-dich-${todayVN()}.csv`);
            toast('Đã xuất file (việc xuất được ghi nhật ký)');
        } catch (e) {
            toast(e.message);
        }
    };
    return (
        <Card title="Tra cứu giao dịch" actions={<Button small onClick={exportCsv}><Icon name="download" size={15} /> Xuất Excel (CSV)</Button>}>
            <form className="filters" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(f); }}>
                <input placeholder="Mã giao dịch, tên khách, số tài khoản, nội dung…" value={f.q} onChange={set('q')} />
                <select value={f.type} onChange={set('type')}><option value="">Mọi loại</option>{Object.entries(TX_TYPE).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select>
                <select value={f.direction} onChange={set('direction')}><option value="">Ghi nợ + ghi có</option><option value="out">Ghi nợ (tiền ra)</option><option value="in">Ghi có (tiền vào)</option></select>
                <input type="date" value={f.from} onChange={set('from')} title="Từ ngày" />
                <input type="date" value={f.to} onChange={set('to')} title="Đến ngày" />
                <input type="number" min="0" step="1000000" placeholder="Từ số tiền" value={f.min} onChange={set('min')} style={{ width: 130 }} />
                <Button kind="primary"><Icon name="search" size={15} /> Lọc</Button>
            </form>
            <ErrorBox error={error} />
            {data && (
                <div className="summary">
                    <span>{data.total.toLocaleString('vi-VN')} bút toán</span>
                    <span>Tổng ghi có <b className="pos">{vnd(data.totalIn)}</b></span>
                    <span>Tổng ghi nợ <b>{vnd(data.totalOut)}</b></span>
                </div>
            )}
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có giao dịch phù hợp</Empty> : data && (
                <>
                    <table className="table table-compact">
                        <thead><tr><th>Thời gian</th><th>Mã giao dịch</th><th>Khách hàng</th><th>Loại</th><th>Đối ứng</th><th>Nội dung</th><th className="num">Số tiền</th><th className="num">Số dư sau</th></tr></thead>
                        <tbody>{data.items.map((t) => (
                            <tr key={t.id}>
                                <td>{dateTime(t.createdAt)}</td><td className="mono">{t.code}</td>
                                <td><a href={'#/customers/' + t.userId}>{t.fullName}</a><div className="muted small mono">{t.accountNo}</div></td>
                                <td>{TX_TYPE[t.type] || t.type}{t.faceVerified && <Badge tone="blue">Khuôn mặt</Badge>}</td>
                                <td>{t.counterpartyName || '—'}<div className="muted small mono">{t.counterpartyAccount}{t.counterpartyBank ? ' · ' + t.counterpartyBank : ''}</div></td>
                                <td className="ellipsis" title={t.note}>{t.note}</td>
                                <td className={'num ' + (t.direction === 'in' ? 'pos' : 'neg')}>{t.direction === 'in' ? '+' : '−'}{money(t.amount)}</td>
                                <td className="num">{money(t.balanceAfter)}</td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={30} onChange={setPage} />
                </>
            )}
        </Card>
    );
}
