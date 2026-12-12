/**
 * Hàng chờ phê duyệt, tức lớp thứ 2 của nguyên tắc "2 người": các việc rủi ro (quyết định khoản vay, hạn mức thẻ, mở
 * khoá khách, hoàn tiền, gửi thông báo hàng loạt, đổi tham số, phát hành ưu đãi) không ai tự làm một mình được. Người
 * thứ nhất LẬP yêu cầu ở trang nghiệp vụ, yêu cầu về đây, người thứ hai có thẩm quyền DUYỆT thì hệ thống mới thực
 * hiện.
 * Trang không tự quyết ai được duyệt: server trả sẵn a.mine (tôi là người lập) và a.canDecide (tôi được duyệt yêu cầu
 * này: đủ quyền, đủ cấp theo giá trị, và không phải người lập). Phía server: backend/src/admin/approvals.js.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { vnd, money, dateTime, ago, APPROVAL, APPLY_TO } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Tabs, Pager, ReasonModal, FormModal, Note, toast, useLoad } from '../ui.jsx';

/** Loại hồ sơ gốc của yêu cầu → trang để mở xem hồ sơ đó. */
const REF = { loan: 'loans', case: 'cases', user: 'customers' };

/**
 * Chi tiết 1 yêu cầu. Phần "Nội dung đề nghị" dùng chung cho mọi loại yêu cầu: mỗi loại có payload khác nhau (khoản
 * vay có grade, tham số có key / old / value, ưu đãi có startsOn...), nên các dòng viết kiểu "có trường nào hiện
 * trường đó" thay vì chia nhánh theo loại.
 * Bấm Chấp thuận là server thực hiện việc ngay trong cùng lần gọi (giải ngân, hoàn tiền...) và trả về câu kết quả để
 * hiện lên. Không chấp thuận thì hồ sơ gốc giữ nguyên, người lập sửa rồi lập lại được.
 */
function Detail({ id }) {
    const { data: a, error, loading, reload } = useLoad(() => api('/approvals/' + id), [id]);
    const [dialog, setDialog] = useState(null);
    const [note, setNote] = useState('');
    if (loading && !a) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const p = a.payload || {};
    return (
        <>
            <a className="back" href="#/approvals">‹ Hàng chờ phê duyệt</a>
            <Card title={`${a.typeName} · ${a.code}`} actions={<>
                {a.mine && a.status === 'pending' && <Button onClick={() => setDialog('cancel')}>Rút yêu cầu</Button>}
                {a.canDecide && <>
                    <Button kind="danger" onClick={() => setDialog('reject')}>Không chấp thuận</Button>
                    <Button kind="primary" onClick={() => setDialog('approve')}>Chấp thuận</Button>
                </>}
            </>}>
                {a.status === 'pending' && a.mine && <Note>Bạn là người lập yêu cầu này nên không thể tự phê duyệt. Yêu cầu đang chờ {a.levelName}.</Note>}
                {a.status === 'pending' && !a.mine && !a.canDecide && can('approvals.decide') && <Note tone="warn">Yêu cầu vượt thẩm quyền của bạn, cần {a.levelName} phê duyệt.</Note>}
                <div className="grid-2">
                    <div>
                        <h4 className="sub">Nội dung đề nghị</h4>
                        <p className="lead">{a.summary}</p>
                        <Rows items={[
                            a.customerName && ['Khách hàng', <a href={'#/customers/' + a.userId}>{a.customerName}</a>],
                            a.amount > 0 && ['Giá trị', <b>{vnd(a.amount)}</b>],
                            a.refType && REF[a.refType] && ['Hồ sơ gốc', <a href={`#/${REF[a.refType]}/${a.refId}`}>Mở hồ sơ ›</a>],
                            p.decision && ['Đề xuất', p.decision === 'approve' ? <Badge tone="green">Chấp thuận</Badge> : <Badge tone="red">Từ chối</Badge>],
                            p.grade && ['Hạng thẻ điểm', <b>{p.grade}</b>],
                            p.reason && ['Lý do gửi khách', p.reason],
                            p.title && [a.type === 'promotion' ? 'Tên chương trình' : 'Tiêu đề thông báo', p.title],
                            p.summary && ['Mô tả ngắn', p.summary], p.body && [a.type === 'promotion' ? 'Nội dung chi tiết' : 'Nội dung thông báo', p.body],
                            p.startsOn && ['Thời gian áp dụng', `${p.startsOn.split('-').reverse().join('/')} – ${p.endsOn.split('-').reverse().join('/')}`],
                            a.type === 'promotion' && ['Hoàn tiền tự động', p.reward
                                ? `${String(p.reward.percent).replace('.', ',')}% cho ${APPLY_TO[p.reward.applyTo] || p.reward.applyTo}, tối đa ${money(p.reward.maxPerTx)} ₫ mỗi giao dịch, ${p.reward.perCustomer} lần mỗi khách`
                                : 'Không (chương trình chỉ để thông báo)'],
                            a.type === 'promotion' && p.reward && ['Ngân sách chương trình', <b>{vnd(p.reward.budget)}</b>],
                            a.type === 'promotion' && ['Gửi thông báo cho khách', p.notify ? 'Có' : 'Không'],
                            a.type === 'param_change' && ['Tham số', <span className="mono">{p.key}</span>],
                            a.type === 'param_change' && ['Giá trị', <>{String(p.old)} → <b>{String(p.value)}</b></>],
                            a.type === 'loan_product' && p.rate && ['Lãi suất', <>{p.old && p.old.rate !== p.rate && <>{String(p.old.rate).replace('.', ',')}% → </>}<b>{String(p.rate).replace('.', ',')}%/năm</b></>],
                            a.type === 'loan_product' && p.terms && ['Kỳ hạn cho chọn', p.terms.join(', ') + ' tháng'],
                            a.type === 'loan_product' && p.min && ['Số tiền vay', `${money(p.min)} – ${money(p.max)} ₫`],
                            a.type === 'loan_product' && p.kind && ['Loại hồ sơ', p.kind === 'business' ? 'Hộ kinh doanh' : 'Cá nhân'],
                            ['Nhận xét của người lập', a.makerNote]
                        ]} />
                    </div>
                    <div>
                        <h4 className="sub">Luồng phê duyệt</h4>
                        <Rows items={[
                            ['Trạng thái', <StatusBadge value={a.status} labels={APPROVAL} />],
                            ['Người lập', <>{a.makerName} <span className="muted">· {a.makerRole}</span></>], ['Lập lúc', dateTime(a.createdAt)],
                            ['Cấp phê duyệt', a.levelName],
                            a.checkerName && ['Người duyệt', a.checkerName], a.decidedAt && ['Quyết định lúc', dateTime(a.decidedAt)],
                            a.checkerNote && ['Ý kiến người duyệt', a.checkerNote]
                        ]} />
                    </div>
                </div>
            </Card>
            {dialog === 'approve' && (
                <FormModal title="Chấp thuận yêu cầu" confirmText="Chấp thuận và thực hiện" onClose={() => setDialog(null)}
                    onSubmit={async () => { const r = await api(`/approvals/${id}/approve`, { method: 'POST', body: { note } }); toast(r.result || 'Đã chấp thuận'); reload(); }}>
                    <p>{a.summary}</p>
                    <Note tone="warn">Sau khi chấp thuận, hệ thống thực hiện ngay và không hoàn tác được.</Note>
                    <label className="field"><span>Ý kiến phê duyệt (không bắt buộc)</span>
                        <textarea rows={2} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} /></label>
                </FormModal>
            )}
            {dialog === 'reject' && (
                <ReasonModal title="Không chấp thuận" confirmText="Trả lại người lập" label="Lý do (người lập sẽ đọc)" onClose={() => setDialog(null)}
                    intro="Hồ sơ gốc giữ nguyên trạng thái; người lập có thể sửa và lập lại yêu cầu."
                    onSubmit={async (reason) => { await api(`/approvals/${id}/reject`, { method: 'POST', body: { note: reason } }); toast('Đã trả lại yêu cầu'); reload(); }} />
            )}
            {dialog === 'cancel' && (
                <FormModal title="Rút yêu cầu" confirmText="Rút yêu cầu" kind="danger" onClose={() => setDialog(null)}
                    onSubmit={async () => { await api(`/approvals/${id}/cancel`, { method: 'POST', body: {} }); toast('Đã rút yêu cầu'); reload(); }}>
                    Rút yêu cầu <b>{a.code}</b>? Bạn có thể lập lại sau.
                </FormModal>
            )}
        </>
    );
}

/**
 * Danh sách yêu cầu theo trạng thái. Người có quyền duyệt thấy mọi yêu cầu; người chỉ có quyền lập thì server chỉ trả
 * những yêu cầu của chính họ.
 */
function List() {
    const decide = can('approvals.decide');
    const [status, setStatus] = useState('pending');
    const [mine, setMine] = useState(false);
    const [page, setPage] = useState(1);
    const { data, error, loading } = useLoad(() => api(`/approvals?status=${status}&page=${page}&limit=30${mine ? '&mine=1' : ''}`), [status, page, mine]);
    return (
        <Card title={decide ? 'Yêu cầu chờ quyết định' : 'Yêu cầu tôi đã lập'} actions={decide && can('params.propose') && (
            <label className="check"><input type="checkbox" checked={mine} onChange={(e) => { setMine(e.target.checked); setPage(1); }} /> Chỉ yêu cầu tôi lập</label>
        )}>
            <Tabs value={status} onChange={(s) => { setStatus(s); setPage(1); }} items={Object.entries(APPROVAL)} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có yêu cầu</Empty> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Mã</th><th>Loại</th><th>Nội dung</th><th className="num">Giá trị</th><th>Người lập</th><th>Cấp duyệt</th><th>{status === 'pending' ? 'Lập lúc' : 'Người duyệt'}</th><th /></tr></thead>
                        <tbody>{data.items.map((a) => (
                            <tr key={a.id} className="clickable" onClick={() => { window.location.hash = '#/approvals/' + a.id; }}>
                                <td className="mono">{a.code}</td><td>{a.typeName}</td><td className="wrap">{a.summary}</td>
                                <td className="num">{a.amount > 0 ? vnd(a.amount) : '—'}</td>
                                <td>{a.makerName}<div className="muted small">{a.makerRole}</div></td><td>{a.levelName}</td>
                                <td>{status === 'pending' ? <span title={dateTime(a.createdAt)}>{ago(a.createdAt)}</span> : <>{a.checkerName || '—'}<div className="muted small">{dateTime(a.decidedAt)}</div></>}</td>
                                <td>{a.canDecide ? <Badge tone="amber">Chờ bạn duyệt</Badge> : a.mine && a.status === 'pending' ? <Badge>Của bạn</Badge> : null}</td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} limit={30} onChange={setPage} />
                </>
            )}
        </Card>
    );
}

/**
 * #/approvals là danh sách, #/approvals/12 là chi tiết yêu cầu 12. Các trang khác cũng chia List / Detail theo cách
 * này.
 */
export default function Approvals({ param }) {
    return param ? <Detail id={param} /> : <List />;
}
