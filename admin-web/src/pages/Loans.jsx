/**
 * Tín dụng: hồ sơ vay của khách. Quyết định 1 khoản vay đi qua 2 người:
 *   1. Chuyên viên tín dụng xem hồ sơ + thẻ điểm rồi lập TỜ TRÌNH (đề xuất cho vay hoặc từ chối) ở trang này
 *   2. Tờ trình sang Hàng chờ phê duyệt, cấp có thẩm quyền chấp thuận thì hệ thống mới giải ngân / từ chối
 * Vì vậy trang này không có nút "Duyệt". Phía server: backend/src/admin/credit.js, điểm tín dụng:
 * services/scoring.js.
 */
import Docs from '../docs.jsx';
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { go } from '../route.js';
import { vnd, money, dateTime, date, ago, LOAN, EKYC, APPROVAL } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Tabs, FormModal, Note, toast, useLoad } from '../ui.jsx';

/** Màu của hạng thẻ điểm. */
const GRADE = { A: 'green', B: 'green', C: 'amber', D: 'red', E: 'red' };

/**
 * Hộp lập tờ trình thẩm định. Đề xuất mặc định theo hạng thẻ điểm (D, E thì mặc định từ chối) nhưng chuyên viên được
 * chọn khác, kèm nhận xét thẩm định ít nhất 10 ký tự. Đề xuất từ chối phải có thêm lý do gửi khách. Hộp cũng báo
 * trước khoản này cần cấp nào duyệt (theo số tiền).
 */
function Appraise({ loan, onClose, onDone }) {
    const [decision, setDecision] = useState(['D', 'E'].includes(loan.score.grade) ? 'reject' : 'approve');
    const [note, setNote] = useState('');
    const [reason, setReason] = useState('');
    return (
        <FormModal title={'Tờ trình thẩm định · ' + loan.code} confirmText="Trình phê duyệt" onClose={onClose}
            onSubmit={async () => {
                const r = await api(`/loans/${loan.id}/appraise`, { method: 'POST', body: { decision, note, reason } });
                toast('Đã trình ' + r.approvalCode);
                onDone();
            }}>
            <p>Hệ thống gợi ý: <b>{loan.score.recommendation}</b> (hạng {loan.score.grade}, {loan.score.total}/100 điểm). Quyết định cuối cùng thuộc cấp phê duyệt.</p>
            <div className="choice">
                <label className={decision === 'approve' ? 'on' : ''}><input type="radio" checked={decision === 'approve'} onChange={() => setDecision('approve')} /> Đề xuất cho vay</label>
                <label className={decision === 'reject' ? 'on' : ''}><input type="radio" checked={decision === 'reject'} onChange={() => setDecision('reject')} /> Đề xuất từ chối</label>
            </div>
            <label className="field"><span>Nhận xét thẩm định (nội bộ, ít nhất 10 ký tự)</span>
                <textarea rows={3} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} placeholder="Nguồn trả nợ, mức độ tin cậy của thông tin, rủi ro chính…" /></label>
            {decision === 'reject' && (
                <label className="field"><span>Lý do gửi cho khách hàng</span>
                    <textarea rows={2} value={reason} maxLength={300} onChange={(e) => setReason(e.target.value)} /></label>
            )}
            <Note>Khoản {vnd(loan.amount)} cần <b>{loan.requiredLevel === 'director' ? 'Giám đốc chi nhánh' : 'Kiểm soát viên'}</b> phê duyệt.</Note>
        </FormModal>
    );
}

/**
 * Chi tiết hồ sơ vay: thông tin khoản vay, khách hàng, thẻ điểm, giấy tờ đính kèm, lịch sử tờ trình, lịch trả nợ.
 * Đang có 1 tờ trình chờ duyệt (pending) thì không lập thêm được tờ nữa.
 */
function Detail({ id }) {
    const { data: l, error, loading, reload } = useLoad(() => api('/loans/' + id), [id]);
    const [open, setOpen] = useState(false);
    if (loading && !l) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const pending = l.approvals.find((a) => a.status === 'pending');
    return (
        <>
            <a className="back" href="#/loans">‹ Danh sách hồ sơ tín dụng</a>
            <Card title={`${l.productName} · ${l.code}`} actions={<>
                <StatusBadge value={l.status} labels={LOAN} />
                {l.status === 'pending' && !pending && can('loans.appraise') && <Button kind="primary" onClick={() => setOpen(true)}>Lập tờ trình thẩm định</Button>}
            </>}>
                {pending && <Note>Tờ trình <a href={'#/approvals/' + pending.id}><b>{pending.code}</b></a> của {pending.makerName} đang chờ {pending.levelName} phê duyệt.</Note>}
                {l.status === 'active' && l.overdue && <Note tone="warn">Quá hạn {l.overdueDays} ngày · {l.debtGroupName} (nhóm {l.debtGroup}) · lãi phạt tạm tính {vnd(l.lateFee)}</Note>}
                <div className="grid-2">
                    <div>
                        <h4 className="sub">Khoản vay</h4>
                        <Rows items={[
                            ['Số tiền', <b>{vnd(l.amount)}</b>], ['Kỳ hạn', l.months + ' tháng'], ['Lãi suất', l.rate + '%/năm'],
                            ['Cách trả', l.method === 'equal' ? 'Trả đều hằng tháng' : 'Dư nợ giảm dần'], ['Mục đích', l.purpose],
                            ['Tài sản đảm bảo', l.collateral || 'Không (tín chấp)'], ['Kỳ trả đầu', vnd(l.firstPayment)],
                            l.status === 'active' && ['Dư nợ gốc', vnd(l.remainingPrincipal)], l.status === 'active' && ['Đã trả', `${l.paidPeriods}/${l.months} kỳ`],
                            l.lateFeePaid > 0 && ['Lãi phạt đã thu', vnd(l.lateFeePaid)], l.reason && ['Lý do từ chối', l.reason], ['Nộp lúc', dateTime(l.createdAt)]
                        ]} />
                    </div>
                    <div>
                        <h4 className="sub">Khách hàng</h4>
                        <Rows items={[
                            ['Họ tên', <a href={'#/customers/' + l.userId}>{l.fullName}</a>], ['Tài khoản', <span className="mono">{l.accountNo}</span>],
                            ['Định danh', <StatusBadge value={l.ekycStatus} labels={EKYC} />], ['Khách hàng từ', date(l.customerSince)],
                            ['Số dư hiện tại', vnd(l.balance)], ['Thu nhập khai báo', l.income ? vnd(l.income) + '/tháng' : '—'], ['Nghề nghiệp', l.job],
                            ['Khoản vay khác đang có', `${l.otherLoans.active} khoản · dư nợ ${vnd(l.otherLoans.outstanding)}`],
                            l.business && ['Hộ kinh doanh', `${l.business.name} · ${l.business.field} · MST ${l.business.taxCode}`],
                            l.business && ['Doanh thu khai báo', vnd(l.business.revenue) + '/tháng']
                        ]} />
                        <h4 className="sub">Giấy tờ khách nộp</h4>
                        <Docs items={l.documents} />
                    </div>
                </div>
            </Card>

            <div className="grid-2">
                <Card title="Thẻ điểm thẩm định" actions={<Badge tone={GRADE[l.score.grade]}>Hạng {l.score.grade} · {l.score.total}/100</Badge>}>
                    <table className="table table-compact">
                        <thead><tr><th>Tiêu chí</th><th>Giá trị</th><th className="num">Điểm</th></tr></thead>
                        <tbody>{l.score.factors.map((f) => (
                            <tr key={f.name}><td>{f.name}</td><td>{f.value}</td><td className="num"><b>{f.points}</b><span className="muted">/{f.max}</span></td></tr>
                        ))}</tbody>
                    </table>
                    <p><b>Gợi ý của hệ thống:</b> {l.score.recommendation}</p>
                    <p className="muted small">Nhóm nợ CIC là số liệu giả lập: hệ thống chưa kết nối Trung tâm Thông tin tín dụng quốc gia.</p>
                </Card>
                <Card title="Lịch sử phê duyệt">
                    {l.approvals.length === 0 ? <Empty>Chưa có tờ trình</Empty> : (
                        <ul className="timeline">{l.approvals.map((a) => (
                            <li key={a.id}>
                                <div><a href={'#/approvals/' + a.id} className="mono">{a.code}</a> <StatusBadge value={a.status} labels={APPROVAL} /></div>
                                <div>{a.makerName} đề xuất {a.payload.decision === 'approve' ? 'cho vay' : 'từ chối'}: {a.makerNote}</div>
                                {a.checkerName && <div>{a.checkerName}: {a.checkerNote || (a.status === 'approved' ? 'Chấp thuận' : '')}</div>}
                                <span className="muted small">{dateTime(a.createdAt)}</span>
                            </li>
                        ))}</ul>
                    )}
                </Card>
            </div>

            <Card title="Lịch trả nợ">
                <table className="table table-compact">
                    <thead><tr><th>Kỳ</th><th>Ngày đến hạn</th><th className="num">Gốc</th><th className="num">Lãi</th><th className="num">Tổng trả</th><th>Trạng thái</th></tr></thead>
                    <tbody>{l.schedule.map((r) => (
                        <tr key={r.index}><td>{r.index}</td><td>{r.dueDate ? date(r.dueDate) : 'Sau giải ngân'}</td><td className="num">{money(r.principal)}</td>
                            <td className="num">{money(r.interest)}</td><td className="num">{money(r.total)}</td>
                            <td>{r.paid ? <Badge tone="green">Đã trả</Badge> : l.status === 'active' && l.next && r.index === l.next.index ? (l.overdue ? <Badge tone="red">Quá hạn</Badge> : <Badge tone="amber">Kỳ tới</Badge>) : '—'}</td></tr>
                    ))}</tbody>
                </table>
            </Card>
            {open && <Appraise loan={l} onClose={() => setOpen(false)} onDone={reload} />}
        </>
    );
}

/**
 * Danh sách hồ sơ theo trạng thái. Thẻ "Đang vay" có thêm cột dư nợ và nhóm nợ, thẻ "Chờ quyết định" có cột cho biết
 * hồ sơ đang ở bước thẩm định hay đã trình.
 */
function List({ counts }) {
    const [status, setStatus] = useState('pending');
    const { data, error, loading } = useLoad(() => api('/loans?status=' + status), [status]);
    return (
        <Card title="Hồ sơ tín dụng">
            <Tabs value={status} onChange={setStatus} items={[['pending', 'Chờ quyết định', counts.loans], ['active', 'Đang vay'], ['closed', 'Đã tất toán'], ['rejected', 'Từ chối'], ['cancelled', 'Khách huỷ']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có hồ sơ</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã hồ sơ</th><th>Khách hàng</th><th>Sản phẩm</th><th className="num">Số tiền</th><th>Kỳ hạn</th><th>Thẻ điểm</th>
                        {status === 'active' && <><th className="num">Dư nợ</th><th>Nhóm nợ</th></>}{status === 'pending' && <th>Bước</th>}<th>Nộp lúc</th></tr></thead>
                    <tbody>{data.items.map((l) => (
                        <tr key={l.id} className="clickable" onClick={() => go('loans/' + l.id)}>
                            <td className="mono">{l.code}</td><td><b>{l.fullName}</b><div className="muted small">{l.accountNo}</div></td><td>{l.productName}</td>
                            <td className="num">{money(l.amount)}</td><td>{l.months} tháng</td>
                            <td>{l.grade ? <Badge tone={GRADE[l.grade]}>{l.grade} · {l.scoreTotal}</Badge> : '—'}</td>
                            {status === 'active' && <><td className="num">{money(l.remainingPrincipal)}</td>
                                <td>{l.overdue ? <Badge tone="red">Nhóm {l.debtGroup} · trễ {l.overdueDays} ngày</Badge> : <Badge tone="green">Nhóm 1</Badge>}</td></>}
                            {status === 'pending' && <td>{l.approvalCode ? <Badge tone="amber">Chờ phê duyệt</Badge> : <Badge tone="blue">Chờ thẩm định</Badge>}</td>}
                            <td title={dateTime(l.createdAt)}>{ago(l.createdAt)}</td>
                        </tr>
                    ))}</tbody>
                </table>
            )}
        </Card>
    );
}

/** #/loans là danh sách, #/loans/7 là hồ sơ 7. */
export default function Loans({ param, counts }) {
    return param ? <Detail id={param} /> : <List counts={counts} />;
}
