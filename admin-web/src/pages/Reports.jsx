/**
 * Báo cáo, đối soát. 3 thẻ: báo cáo ngày, đối soát sổ cái, và danh mục tín dụng.
 */
import React, { useState } from 'react';
import { api, download } from '../api.js';
import { vnd, money, date, dateTime, todayVN } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Badge, Button, Tabs, Stat, Note, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

/**
 * Báo cáo hoạt động cuối ngày của 1 ngày (theo giờ Việt Nam), mặc định hôm nay: số bút toán và giá trị theo từng loại
 * giao dịch, từng chiều tiền.
 */
function Daily() {
    const [day, setDay] = useState(todayVN());
    const { data: d, error, loading } = useLoad(() => api('/reports/daily?date=' + day), [day]);
    return (
        <Card title="Báo cáo hoạt động cuối ngày" actions={<>
            <input type="date" value={day} max={todayVN()} onChange={(e) => e.target.value && setDay(e.target.value)} />
            <Button small onClick={() => download(`/reports/daily?date=${day}&format=csv`, `bao-cao-ngay-${day}.csv`).catch((e) => toast(e.message))}><Icon name="download" size={15} /> Xuất Excel (CSV)</Button>
        </>}>
            <ErrorBox error={error} />
            {loading && !d ? <Loading /> : d && <>
                <div className="stats stats-inline">
                    <Stat label="Số bút toán" value={money(d.txCount)} sub={date(d.date)} />
                    <Stat label="Tổng ghi có" value={vnd(d.totalIn)} />
                    <Stat label="Tổng ghi nợ" value={vnd(d.totalOut)} />
                    <Stat label="Giải ngân trong ngày" value={vnd(d.disbursed.amount)} sub={d.disbursed.n + ' khoản'} />
                </div>
                <div className="grid-2">
                    <div>
                        <h4 className="sub">Giao dịch theo loại</h4>
                        {d.lines.length === 0 ? <Empty>Không phát sinh giao dịch</Empty> : (
                            <table className="table table-compact">
                                <thead><tr><th>Loại</th><th>Chiều</th><th className="num">Số bút toán</th><th className="num">Giá trị</th></tr></thead>
                                <tbody>{d.lines.map((l) => <tr key={l.type + l.direction}><td>{l.typeName}</td><td>{l.direction === 'in' ? 'Ghi có' : 'Ghi nợ'}</td>
                                    <td className="num">{l.count}</td><td className="num">{money(l.amount)}</td></tr>)}</tbody>
                            </table>
                        )}
                    </div>
                    <div>
                        <h4 className="sub">Hoạt động trong ngày</h4>
                        <table className="table table-compact"><tbody>
                            <tr><td>Khách hàng mở mới</td><td className="num">{d.newCustomers}</td></tr>
                            <tr><td>eKYC duyệt / từ chối</td><td className="num">{d.ekyc.approved} / {d.ekyc.rejected}</td></tr>
                            <tr><td>Phiếu tra soát mở / đóng</td><td className="num">{d.cases.opened} / {d.cases.closed}</td></tr>
                            <tr><td>Tiền hoàn theo tra soát</td><td className="num">{vnd(d.cases.refunded)}</td></tr>
                            <tr><td>Cảnh báo phát sinh / xác nhận rủi ro</td><td className="num">{d.alerts.raised} / {d.alerts.confirmed}</td></tr>
                            <tr><td>Yêu cầu được chấp thuận / trả lại</td><td className="num">{d.approvals.approved} / {d.approvals.rejected}</td></tr>
                        </tbody></table>
                        <h4 className="sub">Việc hệ thống tự thực hiện</h4>
                        <table className="table table-compact"><tbody>
                            <tr><td>Hoá đơn tự động thanh toán</td><td className="num">{d.automation.autopay_paid} hoá đơn · {vnd(d.automation.autopay_amount)}</td></tr>
                            <tr><td>Tự động thanh toán thất bại (thiếu số dư)</td><td className="num">{d.automation.autopay_failed}</td></tr>
                            <tr><td>Tiết kiệm: trả lãi / đáo hạn</td><td className="num">{d.automation.savings_credits} bút toán · {vnd(d.automation.savings_amount)}</td></tr>
                            <tr><td>Sao kê thẻ tín dụng chốt trong ngày</td><td className="num">{d.automation.statements}</td></tr>
                            {d.cardLines.map((l) => <tr key={l.kind}><td>{l.kindName}</td><td className="num">{l.count} giao dịch · {vnd(l.amount)}</td></tr>)}
                        </tbody></table>
                        <h4 className="sub">Số dư tại thời điểm lập báo cáo</h4>
                        <table className="table table-compact"><tbody>
                            <tr><td>Tiền gửi thanh toán</td><td className="num">{vnd(d.position.deposits)}</td></tr>
                            <tr><td>Tiền gửi tiết kiệm</td><td className="num">{vnd(d.position.savings)}</td></tr>
                            <tr><td>Dư nợ cho vay</td><td className="num">{vnd(d.position.outstanding)}</td></tr>
                            <tr><td>Dư nợ thẻ tín dụng</td><td className="num">{vnd(d.position.card_debt)}</td></tr>
                            <tr><td>Thẻ tín dụng đang quá hạn</td><td className="num">{money(d.position.cards_overdue)}</td></tr>
                            <tr><td>Tổng số khách hàng</td><td className="num">{money(d.position.customers)}</td></tr>
                        </tbody></table>
                    </div>
                </div>
            </>}
        </Card>
    );
}

/**
 * Đối soát sổ cái: nhờ server kiểm tra lại toàn bộ bút toán xem (1) mỗi bút toán có số dư sau = số dư trước ± số
 * tiền, và (2) số dư hiện tại của từng tài khoản có bằng số dư sau bút toán cuối cùng không. Hệ thống chạy đúng thì
 * luôn khớp; có lệch nghĩa là có ai sửa thẳng vào CSDL.
 * Không tự chạy khi mở trang (không dùng useLoad) vì phải quét cả bảng bút toán, chỉ chạy khi bấm nút; mỗi lần chạy
 * được ghi nhật ký.
 */
function Reconciliation() {
    const [r, setR] = useState(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const run = async () => {
        setBusy(true);
        setError(null);
        try {
            setR(await api('/reports/reconciliation'));
        } catch (e) {
            setError(e);
        } finally {
            setBusy(false);
        }
    };
    return (
        <Card title="Đối soát sổ cái" actions={<Button kind="primary" disabled={busy} onClick={run}>{busy ? 'Đang đối soát…' : 'Chạy đối soát'}</Button>}>
            <Note>Kiểm tra 2 điều trên toàn bộ sổ cái: (1) số dư sau mỗi bút toán bằng số dư sau bút toán liền trước cộng/trừ đúng số tiền;
                (2) số dư hiện tại của từng tài khoản bằng số dư sau bút toán cuối cùng. Có lệch nghĩa là dữ liệu bị can thiệp ngoài luồng hoặc có lỗi hệ thống. Mỗi lần chạy được ghi nhật ký.</Note>
            <ErrorBox error={error} />
            {!r ? <Empty>Bấm "Chạy đối soát" để kiểm tra</Empty> : <>
                <div className="stats stats-inline">
                    <Stat label="Kết quả" value={r.ok ? 'KHỚP' : 'CÓ LỆCH'} tone={r.ok ? 'green' : 'red'} sub={dateTime(r.checkedAt)} />
                    <Stat label="Tài khoản đã kiểm" value={money(r.accounts)} />
                    <Stat label="Bút toán đã kiểm" value={money(r.entries)} />
                    <Stat label="Tổng số dư" value={vnd(r.totalBalance)} />
                </div>
                {r.balanceMismatches.length > 0 && <>
                    <h4 className="sub">Tài khoản có số dư lệch sổ cái</h4>
                    <table className="table table-compact"><thead><tr><th>Số tài khoản</th><th>Chủ tài khoản</th><th className="num">Số dư đang ghi</th><th className="num">Theo sổ cái</th><th className="num">Chênh lệch</th><th>Bút toán cuối</th></tr></thead>
                        <tbody>{r.balanceMismatches.map((m) => <tr key={m.accountNo}><td className="mono">{m.accountNo}</td><td>{m.fullName}</td><td className="num">{money(m.balance)}</td>
                            <td className="num">{money(m.ledgerBalance)}</td><td className="num"><b>{money(m.balance - m.ledgerBalance)}</b></td><td className="mono">{m.lastTx}</td></tr>)}</tbody></table>
                </>}
                {r.brokenEntries.length > 0 && <>
                    <h4 className="sub">Bút toán có số dư sau không khớp</h4>
                    <table className="table table-compact"><thead><tr><th>Mã giao dịch</th><th>Số tài khoản</th><th>Thời gian</th><th className="num">Phải là</th><th className="num">Đang ghi</th></tr></thead>
                        <tbody>{r.brokenEntries.map((m) => <tr key={m.txCode}><td className="mono">{m.txCode}</td><td className="mono">{m.accountNo}</td><td>{dateTime(m.createdAt)}</td>
                            <td className="num">{money(m.expected)}</td><td className="num"><b>{money(m.actual)}</b></td></tr>)}</tbody></table>
                </>}
            </>}
        </Card>
    );
}

/**
 * Chất lượng dư nợ: dư nợ chia theo nhóm nợ (theo số ngày quá hạn) và danh sách các khoản đang quá hạn kèm lãi phạt.
 */
function Portfolio() {
    const { data: p, error, loading } = useLoad(() => api('/reports/portfolio'));
    if (loading && !p) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    return (
        <Card title="Chất lượng dư nợ">
            <div className="stats stats-inline">
                <Stat label="Tổng dư nợ" value={vnd(p.total)} sub={p.loans + ' khoản đang vay'} />
                <Stat label="Nợ xấu (nhóm 3–5)" value={vnd(p.badDebt)} tone={p.badDebt ? 'red' : null} />
                <Stat label="Tỷ lệ nợ xấu" value={(p.badDebtRatio * 100).toFixed(2) + '%'} tone={p.badDebtRatio > 0.03 ? 'red' : null} sub="Ngưỡng theo dõi: 3%" />
                <Stat label="Khoản đang quá hạn" value={p.overdue.length} tone={p.overdue.length ? 'amber' : null} />
            </div>
            <div className="grid-2">
                <div>
                    <h4 className="sub">Phân nhóm nợ theo số ngày quá hạn</h4>
                    <table className="table table-compact"><thead><tr><th>Nhóm</th><th>Tên nhóm</th><th>Quá hạn</th><th className="num">Số khoản</th><th className="num">Dư nợ</th></tr></thead>
                        <tbody>{p.groups.map((g, i) => <tr key={g.group}><td><Badge tone={g.group === 1 ? 'green' : g.group === 2 ? 'amber' : 'red'}>Nhóm {g.group}</Badge></td><td>{g.name}</td>
                            <td>{['Dưới 10 ngày', '10–90 ngày', '91–180 ngày', '181–360 ngày', 'Trên 360 ngày'][i]}</td><td className="num">{g.count}</td><td className="num">{money(g.outstanding)}</td></tr>)}</tbody></table>
                </div>
                <div>
                    <h4 className="sub">Khoản vay đang quá hạn</h4>
                    {p.overdue.length === 0 ? <Empty>Không có khoản nào quá hạn</Empty> : (
                        <table className="table table-compact"><thead><tr><th>Khoản vay</th><th>Khách hàng</th><th className="num">Dư nợ</th><th>Trễ</th><th className="num">Lãi phạt</th></tr></thead>
                            <tbody>{p.overdue.map((o) => <tr key={o.id}><td><a className="mono" href={'#/loans/' + o.id}>{o.code}</a></td><td>{o.fullName}</td><td className="num">{money(o.outstanding)}</td>
                                <td><Badge tone="red">{o.overdueDays} ngày · nhóm {o.group}</Badge></td><td className="num">{money(o.lateFee)}</td></tr>)}</tbody></table>
                    )}
                </div>
            </div>
        </Card>
    );
}

/** Chuyển giữa 3 thẻ. Mỗi thẻ là 1 component riêng nên chỉ thẻ đang mở mới gọi API. */
export default function Reports() {
    const [tab, setTab] = useState('daily');
    return (
        <>
            <Tabs value={tab} onChange={setTab} items={[['daily', 'Báo cáo cuối ngày'], ['recon', 'Đối soát sổ cái'], ['portfolio', 'Chất lượng dư nợ']]} />
            {tab === 'daily' ? <Daily /> : tab === 'recon' ? <Reconciliation /> : <Portfolio />}
        </>
    );
}
