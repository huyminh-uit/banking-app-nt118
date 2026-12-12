/**
 * Thông báo hàng loạt: soạn 1 thông báo gửi cho mọi khách hàng đang hoạt động. Gửi nhầm là cả hệ thống nhận, nên
 * người soạn chỉ được TRÌNH nội dung; thông báo chỉ đi sau khi người khác duyệt ở Hàng chờ phê duyệt.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { Card, Button, ErrorBox, Confirm, toast, CatMark } from '../ui.jsx';

/** Server trả về mã tờ trình và số khách dự kiến nhận để người soạn biết quy mô trước khi nội dung được duyệt. */
export default function Broadcast() {
    const [title, setTitle] = useState('');
    const [body, setBody] = useState('');
    const [type, setType] = useState('promo');
    const [confirm, setConfirm] = useState(false);
    const [error, setError] = useState(null);
    return (
        <div className="grid-2">
            <Card title="Soạn thông báo gửi khách hàng">
                <ErrorBox error={error} />
                <label className="field">
                    <span>Loại thông báo</span>
                    <select value={type} onChange={(e) => setType(e.target.value)}>
                        <option value="promo">Khuyến mãi / ưu đãi</option>
                        <option value="system">Thông báo hệ thống (bảo trì, cảnh báo lừa đảo…)</option>
                    </select>
                </label>
                <label className="field">
                    <span>Tiêu đề ({title.length}/100)</span>
                    <input value={title} maxLength={100} onChange={(e) => setTitle(e.target.value)} placeholder="VD: Hoàn tiền 5% khi thanh toán hoá đơn" />
                </label>
                <label className="field">
                    <span>Nội dung ({body.length}/300)</span>
                    <textarea rows={4} value={body} maxLength={300} onChange={(e) => setBody(e.target.value)} />
                </label>
                <Button kind="primary" disabled={!title.trim() || !body.trim()} onClick={() => { setError(null); setConfirm(true); }}>Trình phê duyệt nội dung</Button>
            </Card>
            <Card title="Xem trước trên điện thoại">
                <div className="phone-preview">
                    <div className="notif">
                        <div className="notif-app"><span className="logo logo-sm"><CatMark /></span> Banking App · bây giờ</div>
                        <b>{title || 'Tiêu đề thông báo'}</b>
                        <p>{body || 'Nội dung thông báo hiển thị ở đây.'}</p>
                    </div>
                </div>
                <p className="muted small">Thông báo xuất hiện trong mục Thông báo của app và được đẩy về điện thoại (nếu khách bật thông báo).</p>
            </Card>
            {confirm && <Confirm title="Trình duyệt nội dung thông báo" confirmText="Trình phê duyệt"
                message="Nội dung sẽ chuyển tới Kiểm soát viên. Chỉ khi được chấp thuận, thông báo mới gửi tới mọi khách hàng đang hoạt động (và không thu hồi được)."
                onClose={() => setConfirm(false)} onConfirm={async () => {
                    try {
                        const r = await api('/notifications/broadcast', { method: 'POST', body: { title, body, type } });
                        toast(`Đã trình ${r.approvalCode} · dự kiến gửi ${r.recipients} khách hàng`);
                        setTitle('');
                        setBody('');
                    } catch (e) {
                        setError(e);
                    }
                }} />}
        </div>
    );
}
