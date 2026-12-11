/**
 * Chương trình ưu đãi hiện ở mục Ưu đãi trên app. Nhân viên soạn chương trình (tên, mô tả, nội dung, thời gian áp
 * dụng) rồi trình duyệt; được duyệt thì app tự hiện trong đúng khoảng ngày đã đặt, hết ngày tự ẩn. Có thể kết thúc
 * sớm 1 chương trình đang chạy.
 * Chương trình có thể kèm phần hoàn tiền tự động: chọn loại thanh toán được hoàn, % hoàn, trần mỗi giao dịch, số lần
 * mỗi khách và tổng ngân sách. Kiểm soát viên duyệt là duyệt cả mức chi này. Khách thanh toán đúng loại thì server tự
 * hoàn vào tài khoản, chi hết ngân sách thì chương trình tự kết thúc.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { can } from '../session.js';
import { date, dateTime, todayVN, money } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Badge, Button, ReasonModal, FormModal, Note, toast, useLoad } from '../ui.jsx';

/** Nhóm ưu đãi. App hiện tên nhóm thành nhãn nhỏ trên thẻ ưu đãi. */
const CATEGORY = { card: 'Thẻ', loan: 'Vay', savings: 'Tiết kiệm', payment: 'Thanh toán', other: 'Khác' };
/** Tình trạng hiển thị của chương trình → [màu nhãn, chữ]. Server tính sẵn theo ngày hiện tại. */
const PHASE = { live: ['green', 'Đang hiển thị trên app'], upcoming: ['blue', 'Chưa tới ngày bắt đầu'], expired: ['gray', 'Hết thời hạn'], ended: ['red', 'Đã kết thúc sớm'],
    exhausted: ['gray', 'Đã chi hết ngân sách'] };
/** Loại thanh toán được hoàn tiền (giữ giống APPLY ở backend/src/services/cashback.js). */
const APPLY = { bill: 'Mọi hoá đơn', electric: 'Hoá đơn điện', water: 'Hoá đơn nước', internet: 'Cước Internet', tv: 'Cước truyền hình',
    topup: 'Nạp tiền điện thoại' };

/** Cộng n ngày vào ngày dạng YYYY-MM-DD. Tính theo UTC để không bị lệch 1 ngày do múi giờ. */
function addDays(day, n) {
    const d = new Date(day + 'T00:00:00Z');
    d.setUTCDate(d.getUTCDate() + n);
    return d.toISOString().slice(0, 10);
}

/**
 * Hộp soạn chương trình mới, mặc định chạy 30 ngày kể từ hôm nay. Tick "gửi thông báo" thì lúc chương trình được
 * duyệt, mọi khách nhận thêm 1 thông báo trong app.
 */
function Compose({ onClose, onDone }) {
    const [f, setF] = useState({ title: '', summary: '', body: '', category: 'payment', startsOn: todayVN(), endsOn: addDays(todayVN(), 30), notify: true, note: '',
        applyTo: '', percent: '5', maxPerTx: '50000', perCustomer: '1', budget: '5000000' });
    const set = (k) => (e) => setF({ ...f, [k]: e.target.type === 'checkbox' ? e.target.checked : e.target.value });
    return (
        <FormModal wide title="Lập chương trình ưu đãi" confirmText="Trình phê duyệt" onClose={onClose}
            onSubmit={async () => {
                // không chọn loại thanh toán thì chương trình chỉ là thông báo, không gửi phần hoàn tiền
                const reward = f.applyTo ? { applyTo: f.applyTo, percent: Number(f.percent), maxPerTx: Number(f.maxPerTx),
                    perCustomer: Number(f.perCustomer), budget: Number(f.budget) } : null;
                const r = await api('/promotions', { method: 'POST', body: { ...f, reward } });
                toast('Đã trình ' + r.approvalCode);
                onDone();
            }}>
            <div className="grid-2">
                <div>
                    <label className="field"><span>Tiêu đề ({f.title.length}/100)</span>
                        <input value={f.title} maxLength={100} onChange={set('title')} placeholder="VD: Hoàn 5% khi thanh toán hoá đơn điện" /></label>
                    <label className="field"><span>Mô tả ngắn hiện ở danh sách ({f.summary.length}/160)</span>
                        <textarea rows={2} value={f.summary} maxLength={160} onChange={set('summary')} /></label>
                    <label className="field"><span>Nội dung chi tiết, điều kiện áp dụng ({f.body.length}/1500)</span>
                        <textarea rows={7} value={f.body} maxLength={1500} onChange={set('body')} /></label>
                </div>
                <div>
                    <label className="field"><span>Nhóm sản phẩm</span>
                        <select value={f.category} onChange={set('category')}>
                            {Object.entries(CATEGORY).map(([k, name]) => <option key={k} value={k}>{name}</option>)}
                        </select></label>
                    <label className="field"><span>Ngày bắt đầu</span><input type="date" value={f.startsOn} onChange={set('startsOn')} /></label>
                    <label className="field"><span>Ngày kết thúc</span><input type="date" value={f.endsOn} min={f.startsOn} onChange={set('endsOn')} /></label>
                    <label className="field"><span>Hoàn tiền tự động</span>
                        <select value={f.applyTo} onChange={set('applyTo')}>
                            <option value="">Không hoàn tiền (chỉ thông báo)</option>
                            {Object.entries(APPLY).map(([k, name]) => <option key={k} value={k}>{name}</option>)}
                        </select></label>
                    {f.applyTo && (
                        <div className="grid-2">
                            <label className="field"><span>Tỷ lệ hoàn (%)</span><input type="number" min="0.5" max="50" step="0.5" value={f.percent} onChange={set('percent')} /></label>
                            <label className="field"><span>Tối đa mỗi giao dịch (VND)</span><input type="number" min="1000" step="1000" value={f.maxPerTx} onChange={set('maxPerTx')} /></label>
                            <label className="field"><span>Số lần mỗi khách</span><input type="number" min="1" max="100" value={f.perCustomer} onChange={set('perCustomer')} /></label>
                            <label className="field"><span>Ngân sách chương trình (VND)</span><input type="number" min="1000" step="100000" value={f.budget} onChange={set('budget')} /></label>
                        </div>
                    )}
                    <label className="check"><input type="checkbox" checked={f.notify} onChange={set('notify')} /> Gửi thông báo cho khách hàng khi được duyệt</label>
                    <label className="field"><span>Ghi chú cho người duyệt (không bắt buộc)</span>
                        <textarea rows={2} value={f.note} maxLength={300} onChange={set('note')} /></label>
                    <Note>Chương trình chỉ hiện trên app sau khi Kiểm soát viên chấp thuận, trong khoảng thời gian đã chọn.
                        {f.applyTo && ' Tiền hoàn trích từ ngân sách chương trình; chi hết ngân sách thì chương trình tự kết thúc.'}</Note>
                </div>
            </div>
        </FormModal>
    );
}

/**
 * Danh sách chương trình + các chương trình đang chờ duyệt (hiện ở khung ghi chú phía trên). Kết thúc sớm có hiệu lực
 * ngay và không bật lại được, nên bắt nhập lý do.
 */
export default function Promotions() {
    const { data, error, loading, reload } = useLoad(() => api('/promotions'), []);
    const [compose, setCompose] = useState(false);
    const [ending, setEnding] = useState(null);
    const [open, setOpen] = useState(null);
    return (
        <>
            <Card title="Chương trình ưu đãi" actions={can('promotions.request') && <Button kind="primary" onClick={() => setCompose(true)}>Lập chương trình mới</Button>}>
                <ErrorBox error={error} />
                {data && data.pending.length > 0 && (
                    <Note tone="warn">Đang chờ phê duyệt: {data.pending.map((a, i) => (
                        <span key={a.id}>{i > 0 && ', '}<a href={'#/approvals/' + a.id}><b>{a.code}</b></a> ({a.payload.title})</span>
                    ))}</Note>
                )}
                {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Chưa có chương trình nào</Empty> : data && (
                    <table className="table">
                        <thead><tr><th>Mã</th><th>Chương trình</th><th>Nhóm</th><th>Thời gian áp dụng</th><th>Tình trạng</th><th>Người lập / duyệt</th><th /></tr></thead>
                        <tbody>{data.items.map((p) => (
                            <React.Fragment key={p.id}>
                                <tr className="clickable" onClick={() => setOpen(open === p.id ? null : p.id)}>
                                    <td className="mono">{p.code}</td>
                                    <td className="wrap"><b>{p.title}</b><div className="muted small">{p.summary}</div>
                                        {p.reward && <div className="small">Hoàn {String(p.reward.percent).replace('.', ',')}% {APPLY[p.reward.applyTo].toLowerCase()}, tối đa {money(p.reward.maxPerTx)} ₫/giao dịch,
                                            {' '}{p.reward.perCustomer} lần/khách · đã chi <b>{money(p.spent)}</b> / {money(p.budget)} ₫ ({p.rewardCount} lượt)</div>}</td>
                                    <td>{CATEGORY[p.category] || p.category}</td>
                                    <td>{date(p.startsOn)} – {date(p.endsOn)}</td>
                                    <td><Badge tone={PHASE[p.phase][0]}>{PHASE[p.phase][1]}</Badge>{p.endedAt && <div className="muted small">{dateTime(p.endedAt)}</div>}</td>
                                    <td>{p.makerName || '—'}<div className="muted small">{p.checkerName || ''}</div></td>
                                    <td className="actions" onClick={(e) => e.stopPropagation()}>
                                        {p.status === 'active' && p.phase !== 'expired' && can('promotions.end') && <Button small kind="danger" onClick={() => setEnding(p)}>Kết thúc</Button>}
                                    </td>
                                </tr>
                                {open === p.id && <tr><td /><td colSpan={6} className="wrap" style={{ whiteSpace: 'pre-wrap' }}>{p.body}</td></tr>}
                            </React.Fragment>
                        ))}</tbody>
                    </table>
                )}
            </Card>
            {compose && <Compose onClose={() => setCompose(false)} onDone={reload} />}
            {ending && (
                <ReasonModal title={'Kết thúc sớm: ' + ending.title} confirmText="Kết thúc chương trình" label="Lý do kết thúc" onClose={() => setEnding(null)}
                    intro="Chương trình sẽ bị gỡ khỏi app ngay và không bật lại được (muốn chạy lại phải lập chương trình mới)."
                    presets={['Hết ngân sách chương trình', 'Nội dung có sai sót', 'Theo yêu cầu của Ban giám đốc']}
                    onSubmit={async (reason) => { await api(`/promotions/${ending.id}/end`, { method: 'POST', body: { reason } }); toast('Đã kết thúc chương trình'); reload(); }} />
            )}
        </>
    );
}
