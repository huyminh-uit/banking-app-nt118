/**
 * Giám sát giao dịch: danh sách cảnh báo do server tự quét ra theo 4 quy tắc (giao dịch giá trị lớn, chuyển tiền dồn
 * dập, chia nhỏ giao dịch sát ngưỡng xác thực, tài khoản mới mở nhận tiền lớn; ngưỡng nằm ở trang Tham số hệ thống).
 * Cảnh báo KHÔNG tự chặn giao dịch, nó chỉ là tín hiệu để người giám sát xác minh rồi kết luận. Phía server:
 * backend/src/admin/alerts.js.
 */
import React, { useState } from 'react';
import { api } from '../api.js';
import { money, dateTime, ago, ALERT, SEVERITY } from '../format.js';
import { Card, Loading, ErrorBox, Empty, StatusBadge, Badge, Button, Tabs, FormModal, Note, toast, useLoad } from '../ui.jsx';

/**
 * Hộp kết luận 1 cảnh báo: hợp lệ (bỏ qua) hoặc xác nhận rủi ro. Khi xác nhận rủi ro có thể tick khoá luôn tài khoản
 * khách trong cùng lần gửi, khỏi phải sang trang Khách hàng làm thêm bước nữa.
 */
function Resolve({ alert, onClose, onDone }) {
    const [outcome, setOutcome] = useState('cleared');
    const [note, setNote] = useState('');
    const [lock, setLock] = useState(false);
    return (
        <FormModal title={'Kết luận cảnh báo #' + alert.id} confirmText="Lưu kết luận" kind={outcome === 'confirmed' ? 'danger' : 'primary'} onClose={onClose}
            onSubmit={async () => {
                await api(`/alerts/${alert.id}/resolve`, { method: 'POST', body: { outcome, note, lockCustomer: outcome === 'confirmed' && lock } });
                toast('Đã lưu kết luận');
                onDone();
            }}>
            <p><b>{alert.ruleName}</b> · {alert.fullName} ({alert.accountNo})</p>
            <p>{alert.detail}</p>
            <div className="choice">
                <label className={outcome === 'cleared' ? 'on' : ''}><input type="radio" checked={outcome === 'cleared'} onChange={() => setOutcome('cleared')} /> Giao dịch hợp lệ</label>
                <label className={outcome === 'confirmed' ? 'on' : ''}><input type="radio" checked={outcome === 'confirmed'} onChange={() => setOutcome('confirmed')} /> Xác nhận rủi ro</label>
            </div>
            <label className="field"><span>Căn cứ kết luận (ít nhất 10 ký tự)</span>
                <textarea rows={3} value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} placeholder="Đã liên hệ khách / đối chiếu chứng từ / lịch sử giao dịch…" /></label>
            {outcome === 'confirmed' && (
                <>
                    <label className="check"><input type="checkbox" checked={lock} disabled={alert.customerStatus === 'locked'} onChange={(e) => setLock(e.target.checked)} /> Phong toả tài khoản khách hàng ngay</label>
                    {alert.customerStatus === 'locked' && <p className="muted small">Tài khoản này đang bị khoá sẵn.</p>}
                    {lock && <Note tone="warn">Khách bị đăng xuất khỏi mọi thiết bị và không giao dịch được. Gỡ phong toả phải qua phê duyệt.</Note>}
                </>
            )}
        </FormModal>
    );
}

/**
 * Server tự quét mỗi 20 giây; nút "Quét ngay" (POST /alerts/scan) dùng lúc demo hoặc khi muốn thấy kết quả liền. Nút
 * Kết luận chỉ hiện với người có quyền xử lý (server trả cờ canHandle).
 */
export default function Alerts({ counts }) {
    const [status, setStatus] = useState('open');
    const [dialog, setDialog] = useState(null);
    const [scanning, setScanning] = useState(false);
    const { data, error, loading, reload } = useLoad(() => api('/alerts?status=' + status), [status]);
    const scan = async () => {
        setScanning(true);
        try {
            const r = await api('/alerts/scan', { method: 'POST', body: {} });
            toast(`Đã quét ${r.scanned} giao dịch mới`);
            reload();
        } catch (e) {
            toast(e.message);
        } finally {
            setScanning(false);
        }
    };
    return (
        <Card title="Cảnh báo giao dịch đáng ngờ" actions={data && data.canHandle && <Button small disabled={scanning} onClick={scan}>{scanning ? 'Đang quét…' : 'Quét ngay'}</Button>}>
            <Note>Bộ quy tắc tự quét giao dịch mới mỗi 20 giây: giao dịch giá trị lớn, chuyển dồn dập, chia nhỏ sát ngưỡng xác thực khuôn mặt, tài khoản mới mở nhận tiền lớn.
                Ngưỡng nằm ở <a href="#/params">Tham số hệ thống</a>. Cảnh báo không tự chặn giao dịch; người xử lý kết luận sau khi xác minh.</Note>
            <Tabs value={status} onChange={setStatus} items={[['open', 'Chờ xem xét', counts.alerts], ['confirmed', 'Xác nhận rủi ro'], ['cleared', 'Hợp lệ']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có cảnh báo</Empty> : data && (
                <table className="table">
                    <thead><tr><th>#</th><th>Mức</th><th>Quy tắc</th><th>Khách hàng</th><th>Chi tiết</th><th>Giao dịch</th><th>Phát sinh</th>
                        {status === 'open' ? <th /> : <><th>Người xử lý</th><th>Căn cứ</th></>}</tr></thead>
                    <tbody>{data.items.map((a) => (
                        <tr key={a.id}>
                            <td>{a.id}</td><td><StatusBadge value={a.severity} labels={SEVERITY} /></td><td>{a.ruleName}</td>
                            <td><a href={'#/customers/' + a.userId}><b>{a.fullName}</b></a><div className="muted small mono">{a.accountNo}</div>{a.customerStatus === 'locked' && <Badge tone="red">Đang khoá</Badge>}</td>
                            <td className="wrap">{a.detail}</td>
                            <td className="mono">{a.txCode}<div className="muted small">{a.txAmount ? money(a.txAmount) + ' ₫' : ''}</div></td>
                            <td title={dateTime(a.createdAt)}>{ago(a.createdAt)}</td>
                            {status === 'open' ? <td className="actions">{data.canHandle && <Button small kind="primary" onClick={() => setDialog(a)}>Kết luận</Button>}</td>
                                : <><td>{a.handledBy}<div className="muted small">{dateTime(a.handledAt)}</div></td><td className="wrap">{a.handledNote}</td></>}
                        </tr>
                    ))}</tbody>
                </table>
            )}
            {dialog && <Resolve alert={dialog} onClose={() => setDialog(null)} onDone={reload} />}
        </Card>
    );
}
