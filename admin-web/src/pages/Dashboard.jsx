/**
 * Trang Tổng quan: các ô số liệu, biểu đồ 7 ngày và danh sách việc đang chờ.
 * Chỉ gọi 1 API là GET /dashboard. Server tự bỏ những phần người này không có quyền xem, nên trang không kiểm tra
 * quyền mà chỉ cần "có trường nào thì vẽ ô đó" (d.customers && ..., d.system && ...). Mỗi chức danh vì vậy thấy 1
 * trang Tổng quan khác nhau.
 */
import React from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { vnd, money, date } from '../format.js';
import { Card, Loading, ErrorBox, Stat, useLoad } from '../ui.jsx';

/**
 * Biểu đồ cột giá trị giao dịch 7 ngày, tự vẽ bằng SVG cho khỏi kéo cả thư viện biểu đồ vào chỉ vì 7 cái cột. Cột cao
 * nhất chiếm hết chiều cao, các cột khác theo tỉ lệ; ngày không có giao dịch vẫn vẽ 1 vạch 2px để thấy là có ngày đó.
 * Số trên đầu cột tính bằng triệu đồng.
 */
function Chart({ days }) {
    const max = Math.max(...days.map((d) => d.volume), 1);
    const W = 640, H = 200, pad = 28, bw = (W - pad * 2) / days.length;
    return (
        <svg className="chart" viewBox={`0 0 ${W} ${H + 28}`} role="img" aria-label="Giá trị giao dịch 7 ngày gần nhất">
            {[0, 0.5, 1].map((f) => <line key={f} className="chart-grid" x1={pad} x2={W - pad} y1={H - f * (H - 20)} y2={H - f * (H - 20)} />)}
            {days.map((d, i) => {
                const h = Math.max(2, (d.volume / max) * (H - 20));
                const x = pad + i * bw + bw * 0.2;
                return (
                    <g key={d.day}>
                        <rect className="chart-bar" x={x} y={H - h} width={bw * 0.6} height={h} rx="3"><title>{`${date(d.day)}: ${vnd(d.volume)} · ${d.count} giao dịch`}</title></rect>
                        {d.volume > 0 && <text className="chart-value" x={x + bw * 0.3} y={H - h - 5} textAnchor="middle">{(d.volume / 1e6).toFixed(1)}tr</text>}
                        <text className="chart-label" x={x + bw * 0.3} y={H + 18} textAnchor="middle">{d.day.slice(8)}/{d.day.slice(5, 7)}</text>
                    </g>
                );
            })}
        </svg>
    );
}

/**
 * Các dòng "việc cần xử lý": [trường trong d.todo, chữ hiển thị, trang mở ra khi bấm]. Server chỉ trả những trường
 * thuộc việc của chức danh đang đăng nhập, dòng nào không có trường thì không hiện.
 */
const TODO = [
    ['approvals', 'Yêu cầu chờ tôi phê duyệt', 'approvals'],
    ['myRequests', 'Yêu cầu tôi lập đang chờ duyệt', 'approvals'],
    ['ekyc', 'Hồ sơ eKYC chờ duyệt', 'ekyc'],
    ['loans', 'Hồ sơ vay chờ thẩm định', 'loans'],
    ['credit', 'Hồ sơ thẻ tín dụng chờ thẩm định', 'cards'],
    ['cardsOverdue', 'Thẻ tín dụng quá hạn thanh toán', 'cards'],
    ['cases', 'Phiếu tra soát đang mở', 'cases'],
    ['casesOverdue', 'Phiếu tra soát trễ hạn', 'cases'],
    ['alerts', 'Cảnh báo giao dịch chờ xem xét', 'alerts'],
    ['chats', 'Khách đang chờ trả lời', 'chats']
];

/**
 * Phần số đếm ở menu bên trái cũng lấy từ API này nhưng do App tự hỏi lại mỗi 20 giây; trang này chỉ tải 1 lần khi
 * mở.
 */
export default function Dashboard({ staff }) {
    const { data: d, error, loading } = useLoad(() => api('/dashboard'));
    if (loading && !d) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const todo = TODO.filter(([k]) => d.todo[k] !== undefined);
    return (
        <>
            <div className="stats">
                {d.customers && <Stat label="Khách hàng" value={money(d.customers.total)} sub={`+${d.customers.newToday} hôm nay · ${d.customers.verified} đã định danh · ${d.customers.locked} đang khoá`} href="#/customers" />}
                {d.today && <Stat label="Giao dịch ghi nợ hôm nay" value={money(d.today.count)} sub={vnd(d.today.volume)} href="#/transactions" />}
                {d.deposits !== undefined && <Stat label="Tổng tiền gửi thanh toán" value={vnd(d.deposits)} />}
                {d.loans && <Stat label="Dư nợ cho vay" value={vnd(d.loans.outstanding)} sub={`${d.loans.active} khoản đang vay`} href="#/loans" />}
                {d.system && <>
                    <Stat label="Nhân viên đang hoạt động" value={d.system.staffActive} href="#/staff" />
                    <Stat label="Chưa bật xác thực 2 bước" value={d.system.staffNo2fa} tone={d.system.staffNo2fa ? 'amber' : null} sub="Bắt buộc bật ở lần đăng nhập đầu" />
                    <Stat label="Tài khoản nhân viên đang bị khoá" value={d.system.staffLocked} tone={d.system.staffLocked ? 'red' : null} />
                    <Stat label="Đăng nhập thất bại 24 giờ qua" value={d.system.failedLogins24h} tone={d.system.failedLogins24h > 10 ? 'red' : null} href="#/staff" />
                </>}
            </div>
            <div className={'grid-2' + (d.last7Days ? ' grid-2-wide' : '')}>
                {d.last7Days && <Card title="Giá trị giao dịch ghi nợ 7 ngày gần nhất"><Chart days={d.last7Days} /></Card>}
                <Card title={`Việc cần xử lý · ${staff.roleName}`}>
                    {todo.length === 0 ? <p className="muted">Chức danh này không có hàng chờ nghiệp vụ.</p> : (
                        <ul className="todo">
                            {todo.map(([k, label, href]) => (
                                <li key={k}><a href={'#/' + href}><span>{label}</span><b className={d.todo[k] > 0 ? (k === 'casesOverdue' ? 'hot hot-red' : 'hot') : ''}>{d.todo[k]}</b></a></li>
                            ))}
                        </ul>
                    )}
                    {can('approvals.decide') && <p className="muted small">Yêu cầu do chính bạn lập không nằm trong hàng chờ của bạn: người lập không được tự duyệt.</p>}
                </Card>
            </div>
        </>
    );
}
