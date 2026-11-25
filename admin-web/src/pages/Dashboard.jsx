import React from 'react';
import { api } from '../api.js';
import { money, vnd } from '../format.js';
import { Card, Loading, ErrorBox, useLoad } from '../ui.jsx';

function Stat({ label, value, sub, href }) {
    const body = (
        <>
            <span className="stat-label">{label}</span>
            <b className="stat-value">{value}</b>
            {sub && <span className="stat-sub">{sub}</span>}
        </>
    );
    return href ? <a className="stat stat-link" href={href}>{body}</a> : <div className="stat">{body}</div>;
}

/** Biểu đồ cột giá trị giao dịch 7 ngày (SVG). */
function Bars({ rows }) {
    const max = Math.max(1, ...rows.map((r) => Number(r.volume)));
    const W = 640, H = 220, pad = 28, bw = (W - pad * 2) / rows.length;
    return (
        <svg viewBox={`0 0 ${W} ${H + 40}`} className="chart" role="img" aria-label="Giá trị giao dịch 7 ngày gần nhất">
            {[0, 0.5, 1].map((f) => (
                <line key={f} x1={pad} x2={W - pad} y1={H - f * (H - 20)} y2={H - f * (H - 20)} className="chart-grid" />
            ))}
            {rows.map((r, i) => {
                const h = (Number(r.volume) / max) * (H - 20);
                const x = pad + i * bw + bw * 0.2;
                const d = r.day.split('-');
                return (
                    <g key={r.day}>
                        <title>{`${d[2]}/${d[1]}: ${vnd(r.volume)} · ${r.count} giao dịch`}</title>
                        <rect x={x} y={H - h} width={bw * 0.6} height={Math.max(h, 1)} rx="4" className="chart-bar" />
                        <text x={x + bw * 0.3} y={H + 18} textAnchor="middle" className="chart-label">{d[2]}/{d[1]}</text>
                        {r.volume > 0 && (
                            <text x={x + bw * 0.3} y={H - h - 6} textAnchor="middle" className="chart-value">
                                {Number(r.volume) >= 1e6 ? (Number(r.volume) / 1e6).toFixed(1).replace('.', ',') + 'tr' : money(r.volume)}
                            </text>
                        )}
                    </g>
                );
            })}
        </svg>
    );
}

export default function Dashboard() {
    const { data, error, loading } = useLoad(() => api('/dashboard'));
    if (loading && !data) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const d = data;
    return (
        <>
            <div className="stats">
                <Stat label="Khách hàng" value={money(d.customers.total)} sub={`+${d.customers.newToday} hôm nay · ${d.customers.verified} đã eKYC`} href="#/customers" />
                <Stat label="Giao dịch hôm nay" value={money(d.today.count)} sub={vnd(d.today.volume)} href="#/transactions" />
                <Stat label="Tổng số dư tiền gửi" value={vnd(d.deposits)} sub="Tài khoản thanh toán" />
                <Stat label="Dư nợ cho vay" value={vnd(d.loans.outstanding)} sub={`${d.loans.active} khoản đang vay`} href="#/loans" />
            </div>
            <div className="grid-2">
                <Card title="Giá trị giao dịch 7 ngày gần nhất">
                    <Bars rows={d.last7Days} />
                </Card>
                <Card title="Việc cần xử lý">
                    <ul className="todo">
                        <li><a href="#/ekyc"><span>Hồ sơ eKYC chờ duyệt</span><b className={d.pending.ekyc ? 'hot' : ''}>{d.pending.ekyc}</b></a></li>
                        <li><a href="#/loans"><span>Hồ sơ vay chờ duyệt</span><b className={d.pending.loans ? 'hot' : ''}>{d.pending.loans}</b></a></li>
                        <li><a href="#/cards"><span>Hồ sơ thẻ tín dụng chờ duyệt</span><b className={d.pending.credit ? 'hot' : ''}>{d.pending.credit}</b></a></li>
                        <li><a href="#/chats"><span>Khách đang chờ trả lời</span><b className={d.pending.chats ? 'hot' : ''}>{d.pending.chats}</b></a></li>
                        <li><a href="#/customers"><span>Tài khoản đang bị khoá</span><b>{d.customers.locked}</b></a></li>
                    </ul>
                </Card>
            </div>
        </>
    );
}
