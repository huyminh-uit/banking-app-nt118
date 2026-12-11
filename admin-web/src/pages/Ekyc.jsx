/**
 * Duyệt hồ sơ định danh eKYC: nhân viên so thông tin khách khai với ảnh CCCD 2 mặt và ảnh chân dung, rồi duyệt hoặc
 * từ chối kèm lý do. Phía server: backend/src/admin/ekyc.js.
 */
import React, { useEffect, useState } from 'react';
import { api, imageUrl } from '../api.js';
import { go } from '../route.js';
import { dateTime, date, ago, EKYC } from '../format.js';
import { Card, Loading, ErrorBox, Empty, Rows, StatusBadge, Badge, Button, Tabs, ReasonModal, Confirm, Modal, Note, toast, useLoad } from '../ui.jsx';

/**
 * 1 ảnh của hồ sơ (mặt trước, mặt sau, chân dung), bấm vào để phóng to. Ảnh giấy tờ không có đường dẫn công khai nên
 * phải tải bằng fetch kèm token thành blob rồi mới gán cho thẻ img (thẻ img tự nó không gửi được header
 * Authorization).
 * Khi rời trang phải revokeObjectURL, không thì trình duyệt giữ ảnh trong bộ nhớ tới lúc đóng tab.
 */
function Photo({ id, kind, label }) {
    const [src, setSrc] = useState(null);
    const [zoom, setZoom] = useState(false);
    const [err, setErr] = useState(null);
    useEffect(() => {
        let url;
        imageUrl(`/ekyc/${id}/image/${kind}`).then((u) => { url = u; setSrc(u); }).catch(setErr);
        return () => url && URL.revokeObjectURL(url);
    }, [id, kind]);
    return (
        <figure className="photo">
            {err ? <div className="photo-empty">Không tải được ảnh</div> : src ? <img src={src} alt={label} onClick={() => setZoom(true)} /> : <div className="photo-empty"><span className="spinner" /></div>}
            <figcaption>{label}</figcaption>
            {zoom && <Modal title={label} wide onClose={() => setZoom(false)}><img src={src} alt={label} className="photo-full" /></Modal>}
        </figure>
    );
}

/**
 * Chi tiết 1 hồ sơ. Dòng "Máy kiểm tra ảnh chân dung" là kết quả server tự dò khuôn mặt lúc khách nộp, chỉ để tham
 * khảo; người duyệt vẫn phải tự nhìn ảnh. Từ chối thì lý do được gửi cho khách để chụp và nộp lại.
 */
function Detail({ id }) {
    const { data: e, error, loading, reload } = useLoad(() => api('/ekyc/' + id), [id]);
    const [dialog, setDialog] = useState(null);
    if (loading && !e) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    return (
        <>
            <a className="back" href="#/ekyc">‹ Danh sách hồ sơ</a>
            <Card title={`Hồ sơ eKYC #${e.id} – ${e.fullName}`} actions={e.status === 'pending' && <>
                <Button kind="danger" onClick={() => setDialog('reject')}>Từ chối</Button>
                <Button kind="primary" onClick={() => setDialog('approve')}>Duyệt hồ sơ</Button>
            </>}>
                {e.duplicateOf && <Note tone="warn">Số CCCD này đã gắn với khách hàng khác: <a href={'#/customers/' + e.duplicateOf.id}>{e.duplicateOf.fullName}</a>. Có dấu hiệu mạo danh, không thể duyệt.</Note>}
                {e.attempts > 1 && <Note>Khách đã gửi hồ sơ {e.attempts} lần.</Note>}
                <div className="photos">
                    <Photo id={e.id} kind="front" label="Mặt trước CCCD" />
                    <Photo id={e.id} kind="back" label="Mặt sau CCCD" />
                    <Photo id={e.id} kind="selfie" label="Ảnh chân dung" />
                </div>
                <div className="grid-2">
                    <Rows items={[
                        ['Họ tên trên CCCD', <b>{e.fullName}</b>], ['Tên tài khoản', e.accountName], ['Số CCCD', <span className="mono">{e.idNumber}</span>],
                        ['Ngày sinh', date(e.dob)], ['Giới tính', e.gender], ['Ngày cấp', date(e.idIssued)], ['Địa chỉ', e.address]
                    ]} />
                    <Rows items={[
                        ['Trạng thái', <StatusBadge value={e.status} labels={EKYC} />], ['Số điện thoại', e.phone], ['Gửi lúc', dateTime(e.createdAt)],
                        ['Máy kiểm tra ảnh chân dung', e.faceCheck === 'ok' ? <Badge tone="green">Có khuôn mặt rõ</Badge> : <Badge tone="amber">Chưa kiểm tra được</Badge>],
                        e.reviewedAt && ['Người xử lý', e.reviewedBy], e.reviewedAt && ['Xử lý lúc', dateTime(e.reviewedAt)], e.reason && ['Lý do từ chối', e.reason]
                    ]} />
                </div>
                {e.status === 'pending' && (
                    <div className="checklist">
                        <b>Cần kiểm tra trước khi duyệt:</b>
                        <ul>
                            <li>Ảnh CCCD rõ nét, không bị che, không lóa, còn hạn sử dụng</li>
                            <li>Thông tin khách nhập khớp với thông tin in trên thẻ (số CCCD, họ tên, ngày sinh)</li>
                            <li>Ảnh chân dung là người thật, khớp với ảnh trên CCCD</li>
                        </ul>
                    </div>
                )}
            </Card>
            {dialog === 'approve' && (
                <Confirm title="Duyệt hồ sơ eKYC" confirmText="Duyệt" onClose={() => setDialog(null)}
                    message={<>Xác nhận thông tin của <b>{e.fullName}</b> (CCCD {e.idNumber}) đã khớp với ảnh? Khách sẽ được nâng hạn mức và dùng được xác thực khuôn mặt.</>}
                    onConfirm={async () => { await api(`/ekyc/${id}/approve`, { method: 'POST', body: {} }); toast('Đã duyệt hồ sơ eKYC'); reload(); }} />
            )}
            {dialog === 'reject' && (
                <ReasonModal title="Từ chối hồ sơ eKYC" confirmText="Từ chối" label="Lý do (khách sẽ nhận được)" onClose={() => setDialog(null)}
                    presets={['Ảnh CCCD bị mờ hoặc lóa sáng', 'Thông tin không khớp với CCCD', 'Ảnh chân dung không khớp ảnh trên CCCD', 'CCCD đã hết hạn']}
                    onSubmit={async (reason) => { await api(`/ekyc/${id}/reject`, { method: 'POST', body: { reason } }); toast('Đã từ chối hồ sơ'); reload(); }} />
            )}
        </>
    );
}

/**
 * Danh sách hồ sơ theo trạng thái, mặc định là hàng chờ duyệt. counts là số việc chờ App đã lấy sẵn, dùng để hiện số
 * trên thẻ.
 */
function List({ counts }) {
    const [status, setStatus] = useState('pending');
    const { data, error, loading } = useLoad(() => api('/ekyc?status=' + status), [status]);
    return (
        <Card>
            <Tabs value={status} onChange={setStatus} items={[['pending', 'Chờ duyệt', counts.ekyc], ['approved', 'Đã duyệt'], ['rejected', 'Đã từ chối']]} />
            <ErrorBox error={error} />
            {loading && !data ? <Loading /> : data && data.items.length === 0 ? <Empty>Không có hồ sơ</Empty> : data && (
                <table className="table">
                    <thead><tr><th>Mã</th><th>Khách hàng</th><th>Số CCCD</th><th>Ngày sinh</th><th>Kiểm tra ảnh</th><th>Gửi lúc</th>{status !== 'pending' && <th>Người xử lý</th>}</tr></thead>
                    <tbody>{data.items.map((e) => (
                        <tr key={e.id} className="clickable" onClick={() => go('ekyc/' + e.id)}>
                            <td>#{e.id}</td><td><b>{e.fullName}</b><div className="muted small">{e.phone}</div></td><td className="mono">{e.idNumber}</td>
                            <td>{date(e.dob)}</td><td>{e.faceCheck === 'ok' ? <Badge tone="green">Có khuôn mặt</Badge> : <Badge tone="amber">—</Badge>}</td>
                            <td title={dateTime(e.createdAt)}>{ago(e.createdAt)}</td>{status !== 'pending' && <td>{e.reviewedBy}</td>}
                        </tr>
                    ))}</tbody>
                </table>
            )}
        </Card>
    );
}

/** #/ekyc là danh sách, #/ekyc/5 là hồ sơ 5. */
export default function Ekyc({ param, counts }) {
    return param ? <Detail id={param} /> : <List counts={counts} />;
}
