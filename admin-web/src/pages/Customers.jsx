/**
 * Hồ sơ khách hàng: tìm kiếm, xem toàn cảnh 1 khách (tài khoản, thẻ, khoản vay, giao dịch gần đây, phiếu tra soát,
 * cảnh báo, ghi chú nội bộ), khoá tài khoản và đề nghị mở khoá.
 * Dữ liệu cá nhân (số điện thoại, email, CCCD, địa chỉ) server trả về ở dạng đã che bớt. Muốn xem đầy đủ phải nêu lý
 * do, và lần xem đó được ghi vào nhật ký kiểm toán.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { go } from '../route.js';
import { vnd, money, dateTime, date, ago, EKYC, LOAN, CARD, CASE, ALERT, TX_TYPE } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Pager, ReasonModal, Stat, Note, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

/**
 * Trang chi tiết 1 khách, lấy mọi thứ bằng 1 lần gọi GET /customers/:id.
 * - full: dữ liệu đầy đủ lấy từ POST /customers/:id/reveal sau khi nêu lý do. Chỉ giữ trong state của trang, rời
 * trang hoặc F5 là về lại dạng che, muốn xem tiếp phải nêu lý do lần nữa.
 * - Khoá và mở khoá cố ý không đối xứng: khoá có hiệu lực ngay (đang nghi bị chiếm tài khoản thì phải chặn liền), còn
 * mở khoá chỉ là lập đề nghị, người khác duyệt ở Hàng chờ phê duyệt mới mở.
 */
function Detail({ id }) {
    const { data: c, error, loading, reload } = useLoad(() => api('/customers/' + id), [id]);
    const [dialog, setDialog] = useState(null);
    const [full, setFull] = useState(null);      // dữ liệu đầy đủ sau khi nêu lý do
    const [note, setNote] = useState('');
    if (loading && !c) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const pii = full || c;
    const addNote = async (e) => {
        e.preventDefault();
        if (!note.trim()) return;
        try {
            await api(`/customers/${id}/notes`, { method: 'POST', body: { body: note } });
            setNote('');
            reload();
        } catch (err) {
            toast(err.message);
        }
    };
    return (
        <>
            <a className="back" href="#/customers">‹ Danh sách khách hàng</a>
            <Card title={<>{c.fullName} <span className="muted">· Mã KH {c.id}</span></>} actions={<>
                {c.status === 'locked' ? <Badge tone="red">Đang khoá</Badge> : <Badge tone="green">Hoạt động</Badge>}
                {c.canReveal && !full && <Button small onClick={() => setDialog('reveal')}>Xem thông tin đầy đủ</Button>}
                {c.status === 'active' && can('customers.lock') && <Button small kind="danger" onClick={() => setDialog('lock')}>Khoá tài khoản</Button>}
                {c.status === 'locked' && !c.pendingUnlock && can('customers.unlock.request') && <Button small kind="primary" onClick={() => setDialog('unlock')}>Đề nghị mở khoá</Button>}
            </>}>
                {c.status === 'locked' && <Note tone="warn">Lý do khoá: {c.lockReason || '—'}{c.pendingUnlock && <> · Đề nghị mở khoá <b>{c.pendingUnlock.code}</b> đang chờ phê duyệt</>}</Note>}
                {full && <Note>Đang hiển thị dữ liệu đầy đủ. Lần xem này đã được ghi vào nhật ký kiểm toán.</Note>}
                <div className="stats stats-inline">
                    <Stat label="Số dư tài khoản" value={vnd(c.balance)} sub={'TK ' + c.accountNo} />
                    <Stat label="Giao dịch 30 ngày" value={c.last30Days.count} sub={`Vào ${money(c.last30Days.in)} · Ra ${money(c.last30Days.out)}`} />
                    <Stat label="Hạn mức chuyển tiền/ngày" value={vnd(c.dailyLimit)} />
                    <Stat label="Khách hàng từ" value={date(c.createdAt)} sub={ago(c.createdAt)} />
                </div>
                <div className="grid-2">
                    <Rows items={[
                        ['Số điện thoại', <span className="mono">{pii.phone}</span>], ['Email', pii.email],
                        ['Số CCCD', <span className="mono">{pii.idNumber}</span>], ['Ngày sinh', date(c.dob)], ['Giới tính', c.gender], ['Địa chỉ', pii.address]
                    ]} />
                    <Rows items={[
                        ['Định danh eKYC', <StatusBadge value={c.ekycStatus} labels={EKYC} />], ['Ngày cấp CCCD', date(c.idIssued)],
                        ['Khuôn mặt mẫu', c.hasFace ? <Badge tone="green">Đã đăng ký</Badge> : <Badge>Chưa có</Badge>],
                        ['Ví liên kết', c.wallets.length ? c.wallets.map((w) => w.wallet).join(', ') : 'Không'],
                        ['Sổ tiết kiệm', c.savings.filter((s) => s.status === 'open').length + ' sổ đang mở']
                    ]} />
                </div>
            </Card>

            <div className="grid-2">
                <Card title="Thẻ">
                    {c.cards.length === 0 ? <Empty>Chưa có thẻ</Empty> : (
                        <table className="table table-compact"><thead><tr><th>Số thẻ</th><th>Loại</th><th>Hiệu lực</th><th>Trạng thái</th></tr></thead>
                            <tbody>{c.cards.map((k) => <tr key={k.id}><td className="mono">{k.numberMasked}</td><td>{k.name}</td><td>{k.expiry}</td>
                                <td><StatusBadge value={k.status} labels={CARD} />{k.lockedBy === 'bank' && <Badge tone="red">NH khoá</Badge>}</td></tr>)}</tbody></table>
                    )}
                </Card>
                <Card title="Khoản vay">
                    {c.loans.length === 0 ? <Empty>Chưa có khoản vay</Empty> : (
                        <table className="table table-compact"><thead><tr><th>Mã</th><th className="num">Số tiền</th><th className="num">Dư nợ</th><th>Trạng thái</th></tr></thead>
                            <tbody>{c.loans.map((l) => <tr key={l.code} className={can('loans.view') ? 'clickable' : ''} onClick={() => can('loans.view') && go('loans/' + l.id)}>
                                <td className="mono">{l.code}</td><td className="num">{money(l.amount)}</td><td className="num">{money(l.remainingPrincipal)}</td>
                                <td><StatusBadge value={l.status} labels={LOAN} />{l.overdue && <Badge tone="red">Quá hạn {l.overdueDays} ngày</Badge>}</td></tr>)}</tbody></table>
                    )}
                </Card>
            </div>

            <div className="grid-2">
                <Card title="Ghi chú nội bộ">
                    {can('customers.note') && (
                        <form className="inline-form" onSubmit={addNote}>
                            <input value={note} maxLength={1000} placeholder="Ghi lại nội dung làm việc với khách…" onChange={(e) => setNote(e.target.value)} />
                            <Button kind="primary">Lưu</Button>
                        </form>
                    )}
                    {c.notes.length === 0 ? <Empty>Chưa có ghi chú</Empty> : (
                        <ul className="timeline">{c.notes.map((n) => <li key={n.id}><div>{n.body}</div><span className="muted small">{n.staffName} · {dateTime(n.createdAt)}</span></li>)}</ul>
                    )}
                </Card>
                <Card title="Tra soát, cảnh báo, định danh">
                    <h4 className="sub">Phiếu tra soát</h4>
                    {c.cases.length === 0 ? <p className="muted">Không có</p> : c.cases.map((x) => (
                        <div key={x.id} className="line"><a href={'#/cases/' + x.id} className="mono">{x.code}</a><StatusBadge value={x.status} labels={CASE} /><span className="muted small">{date(x.created_at)}</span></div>
                    ))}
                    <h4 className="sub">Cảnh báo giao dịch</h4>
                    {c.alerts.length === 0 ? <p className="muted">Không có</p> : c.alerts.map((x) => (
                        <div key={x.id} className="line"><span className="wrap">{x.detail}</span><StatusBadge value={x.status} labels={ALERT} /></div>
                    ))}
                    <h4 className="sub">Lịch sử hồ sơ eKYC</h4>
                    {c.ekyc.length === 0 ? <p className="muted">Chưa gửi hồ sơ</p> : c.ekyc.map((x) => (
                        <div key={x.id} className="line"><span>#{x.id} · {dateTime(x.created_at)}</span><StatusBadge value={x.status} labels={EKYC} /><span className="muted small">{x.reviewer || ''}</span></div>
                    ))}
                </Card>
            </div>

            <Card title="30 giao dịch gần nhất" actions={can('tx.view') && <a href="#/transactions">Tra cứu đầy đủ ›</a>}>
                {c.transactions.length === 0 ? <Empty>Chưa có giao dịch</Empty> : (
                    <table className="table table-compact">
                        <thead><tr><th>Thời gian</th><th>Mã GD</th><th>Loại</th><th>Đối ứng</th><th>Nội dung</th><th className="num">Số tiền</th><th className="num">Số dư sau</th></tr></thead>
                        <tbody>{c.transactions.map((t) => (
                            <tr key={t.id}><td>{dateTime(t.createdAt)}</td><td className="mono">{t.code}</td><td>{TX_TYPE[t.type] || t.type}</td>
                                <td>{t.counterpartyName || '—'}</td><td className="ellipsis" title={t.note}>{t.note}</td>
                                <td className={'num ' + (t.direction === 'in' ? 'pos' : 'neg')}>{t.direction === 'in' ? '+' : '−'}{money(t.amount)}</td>
                                <td className="num">{money(t.balanceAfter)}</td></tr>
                        ))}</tbody>
                    </table>
                )}
            </Card>

            <Card title="Thiết bị đã đăng nhập">
                <table className="table table-compact"><thead><tr><th>Thiết bị</th><th>IP</th><th>Đăng nhập lúc</th><th>Dùng gần nhất</th><th>Trạng thái</th></tr></thead>
                    <tbody>{c.sessions.map((s) => <tr key={s.id}><td>{s.device_name || '—'}</td><td className="mono">{s.ip}</td><td>{dateTime(s.created_at)}</td>
                        <td>{dateTime(s.last_used_at)}</td><td>{s.revoked_at ? <Badge>Đã đăng xuất</Badge> : <Badge tone="green">Còn hiệu lực</Badge>}</td></tr>)}</tbody></table>
            </Card>

            {dialog === 'reveal' && (
                <ReasonModal title="Xem thông tin cá nhân đầy đủ" confirmText="Xem" danger={false} label="Lý do cần xem" onClose={() => setDialog(null)}
                    intro="Số điện thoại, email, số CCCD và địa chỉ đang được che. Việc xem đầy đủ sẽ được ghi nhật ký kèm tên bạn và lý do."
                    presets={['Khách gọi tổng đài, cần đối chiếu thông tin', 'Thẩm định hồ sơ vay', 'Xử lý phiếu tra soát', 'Xác minh theo cảnh báo giao dịch']}
                    onSubmit={async (reason) => setFull(await api(`/customers/${id}/reveal`, { method: 'POST', body: { reason } }))} />
            )}
            {dialog === 'lock' && (
                <ReasonModal title={'Khoá tài khoản ' + c.fullName} confirmText="Khoá ngay" label="Lý do khoá" onClose={() => setDialog(null)}
                    intro="Có hiệu lực ngay: khách bị đăng xuất khỏi mọi thiết bị và không giao dịch được. Mở khoá lại phải qua phê duyệt."
                    presets={['Khách báo mất điện thoại', 'Nghi ngờ tài khoản bị chiếm đoạt', 'Giao dịch có dấu hiệu gian lận', 'Theo yêu cầu của cơ quan chức năng']}
                    onSubmit={async (reason) => { await api(`/customers/${id}/lock`, { method: 'POST', body: { reason } }); toast('Đã khoá tài khoản'); reload(); }} />
            )}
            {dialog === 'unlock' && (
                <ReasonModal title="Đề nghị mở khoá tài khoản" confirmText="Gửi đề nghị" danger={false} label="Căn cứ mở khoá" onClose={() => setDialog(null)}
                    intro="Đề nghị sẽ chuyển tới Kiểm soát viên. Tài khoản chỉ được mở sau khi được chấp thuận."
                    presets={['Khách đến quầy, đã đối chiếu CCCD bản gốc', 'Đã xác minh giao dịch với chủ tài khoản', 'Khách đã lấy lại điện thoại, xác minh qua tổng đài']}
                    onSubmit={async (reason) => { const r = await api(`/customers/${id}/unlock-request`, { method: 'POST', body: { reason } }); toast('Đã gửi đề nghị ' + r.approvalCode); reload(); }} />
            )}
        </>
    );
}

/**
 * Danh sách + tìm kiếm. q là chữ đang gõ trong ô, query là bộ lọc đã áp dụng; tách 2 biến để gõ xong bấm Tìm mới gọi
 * API, không gọi theo từng phím. Đổi bộ lọc thì về trang 1.
 */
function List() {
    const [q, setQ] = useState('');
    const [query, setQuery] = useState({ q: '', status: '', ekyc: '' });
    const [page, setPage] = useState(1);
    const { data, error, loading } = useLoad(() => api(`/customers?page=${page}&q=${encodeURIComponent(query.q)}&status=${query.status}&ekyc=${query.ekyc}`), [page, query]);
    const set = (patch) => { setPage(1); setQuery({ ...query, ...patch }); };
    return (
        <Card title="Tra cứu khách hàng">
            <form className="filters" onSubmit={(e) => { e.preventDefault(); set({ q }); }}>
                <input placeholder="Họ tên, số điện thoại, số tài khoản, email hoặc số CCCD (nhập đầy đủ để tìm chính xác)" value={q} onChange={(e) => setQ(e.target.value)} />
                <select value={query.status} onChange={(e) => set({ status: e.target.value })}>
                    <option value="">Mọi trạng thái</option><option value="active">Hoạt động</option><option value="locked">Đang khoá</option>
                </select>
                <select value={query.ekyc} onChange={(e) => set({ ekyc: e.target.value })}>
                    <option value="">Mọi mức định danh</option>{Object.entries(EKYC).filter(([k]) => k !== 'approved').map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
                <Button kind="primary"><Icon name="search" size={15} /> Tìm</Button>
            </form>
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không tìm thấy khách hàng</Empty> : data && (
                <>
                    <table className="table">
                        <thead><tr><th>Mã KH</th><th>Họ tên</th><th>Số điện thoại</th><th>Số tài khoản</th><th className="num">Số dư</th><th>Định danh</th><th>Trạng thái</th><th>Mở TK</th></tr></thead>
                        <tbody>{data.items.map((c) => (
                            <tr key={c.id} className="clickable" onClick={() => go('customers/' + c.id)}>
                                <td>{c.id}</td><td><b>{c.fullName}</b><div className="muted small">{c.email}</div></td><td className="mono">{c.phone}</td>
                                <td className="mono">{c.accountNo}</td><td className="num">{money(c.balance)}</td>
                                <td><StatusBadge value={c.ekycStatus} labels={EKYC} /></td>
                                <td>{c.status === 'locked' ? <Badge tone="red">Đang khoá</Badge> : <Badge tone="green">Hoạt động</Badge>}</td><td>{date(c.createdAt)}</td>
                            </tr>
                        ))}</tbody>
                    </table>
                    <Pager page={page} total={data.total} onChange={setPage} />
                </>
            )}
        </Card>
    );
}

/** #/customers là danh sách, #/customers/12 là hồ sơ của khách 12. */
export default function Customers({ param }) {
    return param ? <Detail id={param} /> : <List />;
}
