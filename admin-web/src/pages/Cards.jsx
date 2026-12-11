/**
 * Trang Thẻ, gồm 2 phần: hồ sơ mở thẻ tín dụng chờ thẩm định (phía trên) và danh sách toàn bộ thẻ đã phát hành (phía
 * dưới) với thao tác khoá / mở khoá và xem dư nợ thẻ tín dụng.
 * Cấp thẻ tín dụng cũng đi 2 lớp như khoản vay: chuyên viên lập tờ trình ở đây, cấp trên duyệt ở Hàng chờ phê duyệt.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { vnd, money, date, dateTime, ago, CARD, EKYC, STATEMENT, CARD_TX } from '../format.js';
import { Card, Loading, ErrorBox, Empty, StatusBadge, Badge, Button, Tabs, Pager, ReasonModal, FormModal, Modal, Rows, Note, toast, useLoad } from '../ui.jsx';
import Docs from '../docs.jsx';
import Icon from '../icons.jsx';

/**
 * Hộp thẩm định hồ sơ thẻ tín dụng: đề xuất cấp (kèm hạn mức) hoặc từ chối (kèm lý do).
 * cap là trần hạn mức được đề xuất: 5 lần thu nhập tháng, và không quá 100 triệu. Server kiểm tra lại đúng 2 điều
 * kiện này (admin/credit.js); tính sẵn ở đây để người dùng thấy giới hạn trước khi gửi.
 * suggested là mức gợi ý: 2 lần thu nhập, làm tròn xuống hàng chục triệu, tối thiểu 10 triệu.
 */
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
            <div className="field"><span>Giấy tờ khách nộp (mở xem trước khi đề xuất)</span><Docs items={app.documents} /></div>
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

/**
 * Bảng hồ sơ mở thẻ. Hồ sơ đã có tờ trình thì hiện mã tờ trình thay cho nút Thẩm định. Trình xong gọi onChanged để
 * bảng thẻ bên dưới tải lại.
 */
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
                            <td className="mono">{a.code}</td><td><a href={'#/customers/' + a.userId}><b>{a.fullName}</b></a><div className="muted small">{a.phone}{a.job ? ' · ' + a.job : ''} · {a.documents.length} giấy tờ</div></td>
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

/**
 * Hộp xem thẻ tín dụng: hạn mức, dư nợ, kỳ sao kê gần nhất, các kỳ trước và giao dịch thẻ (GET /cards/:id/credit).
 */
function CreditDetail({ card, onClose }) {
    const { data: c, error, loading } = useLoad(() => api(`/cards/${card.id}/credit`), [card.id]);
    const st = c && c.statement;
    return (
        <Modal wide title={`Thẻ tín dụng ${card.numberMasked} · ${card.fullName}`} onClose={onClose} footer={<Button onClick={onClose}>Đóng</Button>}>
            <ErrorBox error={error} />
            {loading && !c ? <Loading /> : c && <>
                {st && st.status === 'overdue' && <Note tone="warn">Thẻ quá hạn thanh toán: còn thiếu {vnd(st.minRemaining)} so với mức tối thiểu. Thẻ đang bị chặn chi tiêu cho tới khi khách trả đủ.</Note>}
                <div className="grid-2">
                    <Rows items={[
                        ['Hạn mức', vnd(c.limit)], ['Dư nợ hiện tại', <b>{vnd(c.used)}</b>], ['Còn được chi tiêu', vnd(c.available)],
                        ['Chi tiêu chưa lên sao kê', vnd(c.unbilled)], ['Ngày chốt sao kê kế tiếp', date(c.nextClosing)],
                        ['Lãi suất', c.apr + '%/năm'], ['Thanh toán tối thiểu', c.minRate + '% dư nợ sao kê']
                    ]} />
                    {st ? <Rows items={[
                        ['Sao kê gần nhất', `${date(st.periodFrom)} – ${date(st.periodTo)}`], ['Dư nợ sao kê', vnd(st.balance)], ['Tối thiểu phải trả', vnd(st.minDue)],
                        ['Hạn thanh toán', date(st.dueDate)], ['Đã trả', vnd(st.paid)], ['Còn phải trả', <b>{vnd(st.remaining)}</b>],
                        ['Tình trạng', <Badge tone={st.status === 'overdue' ? 'red' : st.status === 'paid' ? 'green' : 'amber'}>{STATEMENT[st.status]}</Badge>]
                    ]} /> : <Empty>Thẻ chưa có kỳ sao kê nào</Empty>}
                </div>
                {c.statements.length > 1 && <>
                    <h4 className="sub">Các kỳ sao kê</h4>
                    <table className="table table-compact">
                        <thead><tr><th>Kỳ</th><th className="num">Chi tiêu</th><th className="num">Lãi, phí</th><th className="num">Dư nợ cuối kỳ</th><th className="num">Đã trả</th><th>Tình trạng</th></tr></thead>
                        <tbody>{c.statements.map((s) => (
                            <tr key={s.id}><td>{date(s.periodFrom)} – {date(s.periodTo)}</td><td className="num">{money(s.spending)}</td><td className="num">{money(s.charges)}</td>
                                <td className="num">{money(s.balance)}</td><td className="num">{money(s.paid)}</td><td>{STATEMENT[s.status]}</td></tr>
                        ))}</tbody>
                    </table>
                </>}
                <h4 className="sub">Giao dịch thẻ gần đây</h4>
                {c.transactions.length === 0 ? <Empty>Chưa có giao dịch</Empty> : (
                    <table className="table table-compact">
                        <thead><tr><th>Thời gian</th><th>Mã</th><th>Loại</th><th>Nội dung</th><th className="num">Số tiền</th><th className="num">Dư nợ sau</th></tr></thead>
                        <tbody>{c.transactions.map((t) => (
                            <tr key={t.id}><td>{dateTime(t.createdAt)}</td><td className="mono">{t.code}</td><td>{CARD_TX[t.kind] || t.kind}</td>
                                <td className="wrap">{t.merchant ? t.merchant + ' · ' : ''}{t.note}</td>
                                <td className="num">{t.kind === 'payment' ? '−' : '+'}{money(t.amount)}</td><td className="num">{money(t.balanceAfter)}</td></tr>
                        ))}</tbody>
                    </table>
                )}
            </>}
        </Modal>
    );
}

/**
 * Bảng toàn bộ thẻ, tìm theo tên, số điện thoại (phải nhập đủ số), số thẻ và lọc theo loại. version là số Cards tăng
 * lên mỗi khi phần hồ sơ phía trên có thay đổi; cho vào deps của useLoad để bảng này tự tải lại. Khoá, mở khoá thẻ
 * đều phải có lý do.
 */
function AllCards({ version }) {
    const [q, setQ] = useState('');
    const [query, setQuery] = useState('');
    const [page, setPage] = useState(1);
    const [dialog, setDialog] = useState(null);
    const [kind, setKind] = useState('all');
    const [credit, setCredit] = useState(null);
    const { data, error, loading, reload } = useLoad(() => api(`/cards?page=${page}&q=${encodeURIComponent(query)}&kind=${kind}`), [page, query, version, kind]);
    return (
        <Card title="Thẻ đang lưu hành" actions={
            <form className="search" onSubmit={(e) => { e.preventDefault(); setPage(1); setQuery(q); }}>
                <Icon name="search" size={16} />
                <input placeholder="Tên, SĐT đầy đủ, số thẻ…" value={q} onChange={(e) => setQ(e.target.value)} />
            </form>
        }>
            <Tabs value={kind} onChange={(k) => { setPage(1); setKind(k); }} items={[['all', 'Tất cả'], ['credit', 'Thẻ tín dụng'], ['overdue', 'Tín dụng quá hạn']]} />
            <Note>Số thẻ luôn được che. Nhân viên không xem được số thẻ đầy đủ, mã CVV hay PIN của khách.</Note>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty /> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Số thẻ</th><th>Loại thẻ</th><th>Chủ thẻ</th><th>Hiệu lực</th><th className="num">Hạn mức tín dụng</th><th className="num">Dư nợ</th><th>Trạng thái</th><th /></tr></thead>
                        <tbody>{data.items.map((k) => (
                            <tr key={k.id}>
                                <td className="mono">{k.numberMasked}</td><td>{k.name}{!k.physical && <span className="muted small"> · phi vật lý</span>}</td>
                                <td><a href={'#/customers/' + k.userId}>{k.fullName}</a></td><td>{k.expiry}</td>
                                <td className="num">{k.credit ? vnd(k.creditLimit) : '—'}</td>
                                <td className="num">{k.credit ? <>{vnd(k.creditUsed)}{k.statementStatus === 'overdue' && <div><Badge tone="red">Quá hạn</Badge></div>}</> : '—'}</td>
                                <td><StatusBadge value={k.status} labels={CARD} />{k.lockedBy === 'bank' && <Badge tone="red">NH khoá</Badge>}</td>
                                <td className="actions">
                                    {k.credit && <Button small onClick={() => setCredit(k)}>Dư nợ, sao kê</Button>}
                                    {k.status === 'active' && can('cards.lock') && <Button small kind="danger" onClick={() => setDialog({ type: 'lock', card: k })}>Khoá</Button>}
                                    {k.status === 'locked' && can('cards.unlock') && <Button small onClick={() => setDialog({ type: 'unlock', card: k })}>Mở khoá</Button>}
                                </td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} onChange={setPage} />
                </>
            )}
            {credit && <CreditDetail card={credit} onClose={() => setCredit(null)} />}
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

/** Ghép 2 phần; giữ biến version để phần trên báo cho phần dưới tải lại. */
export default function Cards({ counts }) {
    const [version, setVersion] = useState(0);
    return (
        <>
            <Applications counts={counts} onChanged={() => setVersion((x) => x + 1)} />
            <AllCards version={version} />
        </>
    );
}
