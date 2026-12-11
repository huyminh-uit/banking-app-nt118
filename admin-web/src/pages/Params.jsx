/**
 * Tham số hệ thống: các con số vận hành (hạn mức, lãi suất, ngưỡng cảnh báo...) được đưa ra khỏi code để đổi mà không
 * phải deploy lại. Đổi tham số là việc ảnh hưởng mọi khách nên cũng đi 2 lớp: đề nghị ở đây, duyệt ở Hàng chờ phê
 * duyệt, duyệt xong server áp dụng ngay.
 * Danh sách tham số, đơn vị và khoảng giá trị cho phép khai báo ở backend/src/admin/params.js.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { money, dateTime } from '../format.js';
import { Card, Loading, ErrorBox, Badge, Button, FormModal, Note, toast, useLoad } from '../ui.jsx';

/** Giá trị kèm đơn vị: tiền thì thêm dấu chấm phân cách và ₫. */
const show = (p, v) => (p.unit === 'VND' ? money(v) + ' ₫' : `${v} ${p.unit}`);

/** Hộp đề nghị đổi 1 tham số: giá trị mới + lý do. Server kiểm tra giá trị có nằm trong khoảng cho phép không. */
function Propose({ param, onClose, onDone }) {
    const [value, setValue] = useState(String(param.value));
    const [note, setNote] = useState('');
    return (
        <FormModal title="Đề nghị đổi tham số" confirmText="Trình Giám đốc duyệt" onClose={onClose}
            onSubmit={async () => { const r = await api('/params/' + param.key, { method: 'POST', body: { value: Number(value), note } }); toast('Đã trình ' + r.approvalCode); onDone(); }}>
            <p><b>{param.label}</b></p>
            {param.help && <p className="muted">{param.help}</p>}
            <label className="field"><span>Giá trị mới ({param.unit}) · cho phép từ {money(param.min)} đến {money(param.max)}</span>
                <input type="number" min={param.min} max={param.max} step="any" value={value} onChange={(e) => setValue(e.target.value)} /></label>
            <p className="muted small">Đang áp dụng: {show(param, param.value)} · mặc định {show(param, param.defaultValue)}</p>
            <label className="field"><span>Lý do thay đổi (ít nhất 10 ký tự)</span>
                <textarea rows={3} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} /></label>
        </FormModal>
    );
}

/**
 * Bảng tham số. Tham số đang có đề nghị chờ duyệt thì hiện mã đề nghị thay cho nút; nút "Đề nghị đổi" chỉ hiện với
 * người có quyền (cờ canPropose từ server).
 */
export default function Params() {
    const { data, error, loading, reload } = useLoad(() => api('/params'));
    const [dialog, setDialog] = useState(null);
    if (loading && !data) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    return (
        <Card title="Tham số hệ thống">
            <Note>Tham số điều khiển hạn mức phê duyệt, ngưỡng cảnh báo, lãi phạt và thời hạn tra soát. Thay đổi chỉ có hiệu lực sau khi Giám đốc chi nhánh chấp thuận; mọi lần đổi đều lưu giá trị cũ và mới trong nhật ký.</Note>
            <table className="table">
                <thead><tr><th>Tham số</th><th className="num">Đang áp dụng</th><th className="num">Mặc định</th><th>Cập nhật gần nhất</th><th /></tr></thead>
                <tbody>{data.items.map((p) => (
                    <tr key={p.key}>
                        <td><b>{p.label}</b><div className="muted small">{p.help}</div><div className="muted small mono">{p.key}</div></td>
                        <td className="num"><b>{show(p, p.value)}</b></td><td className="num muted">{show(p, p.defaultValue)}</td>
                        <td>{p.updatedAt ? <>{p.updatedBy}<div className="muted small">{dateTime(p.updatedAt)}</div></> : <span className="muted">Chưa đổi</span>}</td>
                        <td className="actions">{p.pendingApproval ? <Badge tone="amber">Chờ duyệt · {p.pendingApproval}</Badge>
                            : data.canPropose && <Button small onClick={() => setDialog(p)}>Đề nghị đổi</Button>}</td>
                    </tr>
                ))}</tbody>
            </table>
            {dialog && <Propose param={dialog} onClose={() => setDialog(null)} onDone={reload} />}
        </Card>
    );
}
