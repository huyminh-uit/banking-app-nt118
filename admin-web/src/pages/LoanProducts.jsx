/**
 * Danh mục sản phẩm vay hiện trên app của khách. Ai xem được khoản vay thì xem được trang này; riêng Kiểm soát viên có
 * nút đề xuất thêm sản phẩm, sửa điều kiện (lãi suất, kỳ hạn, hạn mức), ngừng hoặc mở lại.
 * Trang này không sửa trực tiếp được gì: mỗi lần bấm chỉ tạo 1 đề xuất nằm ở Hàng chờ phê duyệt, Giám đốc chi nhánh
 * chấp thuận thì thay đổi mới có hiệu lực và app thấy ngay. Khoản vay đã giải ngân giữ lãi suất cũ của nó.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { dateTime, money } from '../format.js';
import { Card, Loading, ErrorBox, Badge, Button, FormModal, Note, toast, useLoad } from '../ui.jsx';

/** Loại hồ sơ của sản phẩm: quyết định khách phải khai gì khi đăng ký vay trên app. */
const KIND = { consumer: 'Cá nhân (khai thu nhập)', business: 'Hộ kinh doanh (khai doanh thu)' };

/** "12" → "12", "10.5" → "10,5" */
const pct = (n) => String(n).replace('.', ',');

/**
 * Hộp đề xuất. mode: create (thêm sản phẩm), update (sửa điều kiện sản phẩm p), stop / resume (chỉ cần lý do).
 * Kỳ hạn nhập dạng "6, 12, 24" rồi tách thành mảng số trước khi gửi.
 */
function Propose({ mode, p, onClose, onDone }) {
    const [f, setF] = useState({
        kind: p ? p.kind : 'consumer', name: p ? p.name : '', rate: p ? String(p.rate) : '12', terms: p ? p.terms.join(', ') : '6, 12, 24',
        min: p ? String(p.min) : '10000000', max: p ? String(p.max) : '100000000', note: ''
    });
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const full = mode === 'create' || mode === 'update';
    const title = { create: 'Đề xuất sản phẩm vay mới', update: 'Đề xuất sửa: ' + (p && p.name), stop: 'Đề xuất ngừng: ' + (p && p.name), resume: 'Đề xuất mở lại: ' + (p && p.name) }[mode];
    return (
        <FormModal wide={full} title={title} confirmText="Trình Giám đốc duyệt" onClose={onClose}
            onSubmit={async () => {
                const body = { action: mode, key: p && p.key, note: f.note };
                if (full) {
                    Object.assign(body, { kind: f.kind, name: f.name, rate: Number(f.rate.replace(',', '.')), min: Number(f.min), max: Number(f.max),
                        terms: f.terms.split(',').map((x) => parseInt(x, 10)).filter((x) => x > 0) });
                }
                const r = await api('/loan-products', { method: 'POST', body });
                toast('Đã trình ' + r.approvalCode);
                onDone();
            }}>
            {full && (
                <div className="grid-2">
                    <div>
                        <label className="field"><span>Tên sản phẩm ({f.name.length}/60)</span>
                            <input value={f.name} maxLength={60} onChange={set('name')} placeholder="VD: Vay mua xe máy trả góp" /></label>
                        <label className="field"><span>Loại hồ sơ</span>
                            <select value={f.kind} onChange={set('kind')} disabled={mode === 'update'}>
                                {Object.entries(KIND).map(([k, name]) => <option key={k} value={k}>{name}</option>)}
                            </select></label>
                        <label className="field"><span>Lãi suất (%/năm)</span><input value={f.rate} onChange={set('rate')} inputMode="decimal" /></label>
                    </div>
                    <div>
                        <label className="field"><span>Các kỳ hạn cho chọn (tháng, cách nhau dấu phẩy)</span><input value={f.terms} onChange={set('terms')} placeholder="6, 12, 24" /></label>
                        <label className="field"><span>Số tiền vay tối thiểu (VND)</span><input type="number" min="1000000" step="1000000" value={f.min} onChange={set('min')} /></label>
                        <label className="field"><span>Số tiền vay tối đa (VND)</span><input type="number" min="1000000" step="1000000" value={f.max} onChange={set('max')} /></label>
                    </div>
                </div>
            )}
            <label className="field"><span>Lý do đề xuất</span>
                <textarea rows={2} value={f.note} maxLength={500} onChange={set('note')} placeholder="VD: Theo biểu lãi suất mới áp dụng từ tháng 1" /></label>
            <Note>{mode === 'update' ? 'Điều kiện mới chỉ áp dụng cho hồ sơ nộp sau khi được duyệt. Khoản vay đã giải ngân giữ nguyên lãi suất cũ.'
                : mode === 'stop' ? 'Sản phẩm sẽ bị gỡ khỏi app, khách không nộp được hồ sơ mới. Các khoản vay đang chạy không bị ảnh hưởng.'
                    : 'Thay đổi chỉ có hiệu lực sau khi Giám đốc chi nhánh chấp thuận.'}</Note>
        </FormModal>
    );
}

export default function LoanProducts() {
    const { data, error, loading, reload } = useLoad(() => api('/loan-products'), []);
    const [dialog, setDialog] = useState(null);   // { mode, p }
    return (
        <>
            <Card title="Sản phẩm vay" actions={data && data.canPropose && <Button kind="primary" onClick={() => setDialog({ mode: 'create' })}>Đề xuất sản phẩm mới</Button>}>
                <ErrorBox error={error} />
                {data && data.pending.length > 0 && (
                    <Note tone="warn">Đang chờ Giám đốc duyệt: {data.pending.map((a, i) => (
                        <span key={a.id}>{i > 0 && ', '}<a href={'#/approvals/' + a.id}><b>{a.code}</b></a> ({a.summary})</span>
                    ))}</Note>
                )}
                {loading && !data ? <Loading /> : data && (
                    <table className="table">
                        <thead><tr><th>Mã</th><th>Sản phẩm</th><th>Lãi suất</th><th>Kỳ hạn (tháng)</th><th>Số tiền vay</th><th>Đang dùng</th><th>Tình trạng</th><th /></tr></thead>
                        <tbody>{data.items.map((p) => (
                            <tr key={p.key}>
                                <td className="mono">{p.key}</td>
                                <td className="wrap"><b>{p.name}</b><div className="muted small">{KIND[p.kind]}</div></td>
                                <td><b>{pct(p.rate)}%</b>/năm</td>
                                <td>{p.terms.join(', ')}</td>
                                <td>{money(p.min)} – {money(p.max)} ₫</td>
                                <td>{p.activeLoans} khoản vay<div className="muted small">{p.pendingLoans} hồ sơ chờ</div></td>
                                <td>{p.status === 'active' ? <Badge tone="green">Đang nhận hồ sơ</Badge> : <Badge tone="gray">Đã ngừng</Badge>}
                                    {p.checkerName && <div className="muted small">Duyệt: {p.checkerName}, {dateTime(p.updatedAt)}</div>}</td>
                                <td className="actions">
                                    {data.canPropose && <Button small onClick={() => setDialog({ mode: 'update', p })}>Sửa</Button>}
                                    {data.canPropose && (p.status === 'active'
                                        ? <Button small kind="danger" onClick={() => setDialog({ mode: 'stop', p })}>Ngừng</Button>
                                        : <Button small onClick={() => setDialog({ mode: 'resume', p })}>Mở lại</Button>)}
                                </td>
                            </tr>
                        ))}</tbody>
                    </table>
                )}
            </Card>
            {dialog && <Propose mode={dialog.mode} p={dialog.p} onClose={() => setDialog(null)} onDone={reload} />}
        </>
    );
}
