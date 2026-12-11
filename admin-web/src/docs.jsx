import React, { useState } from 'react';
import { download, imageUrl } from './api.js';
import { fileSize } from './format.js';
import { Modal, Button, toast } from './ui.jsx';
import Icon from './icons.jsx';

/**
 * Danh sách giấy tờ khách nộp kèm hồ sơ (dùng ở trang Tín dụng và trang Thẻ). Ảnh thì xem ngay trong hộp thoại, PDF
 * thì tải về máy để mở.
 * File không có đường dẫn công khai: phải tải qua API kèm token nhân viên (imageUrl / download trong api.js), và mỗi
 * lần mở server ghi 1 dòng VIEW_DOCUMENT vào nhật ký kiểm toán.
 */
export default function Docs({ items }) {
    const [view, setView] = useState(null);
    if (!items || items.length === 0) return <span className="muted">Không có giấy tờ đính kèm</span>;
    const open = async (d) => {
        try {
            if (d.mime.startsWith('image/')) setView({ doc: d, url: await imageUrl('/documents/' + d.id) });
            else await download('/documents/' + d.id, d.name);
        } catch (e) {
            toast(e.message);
        }
    };
    return (
        <>
            <div className="chips" style={{ marginBottom: 0 }}>
                {items.map((d) => (
                    <button key={d.id} type="button" className="chip" title={`${d.name} · ${fileSize(d.size)}`} onClick={() => open(d)}>
                        <Icon name="file" size={13} /> {d.kindName} <span className="muted">· {d.mime === 'application/pdf' ? 'PDF' : 'ảnh'} · {fileSize(d.size)}</span>
                    </button>
                ))}
            </div>
            {view && (
                <Modal wide title={`${view.doc.kindName} · ${view.doc.name}`} onClose={() => setView(null)} footer={<Button onClick={() => setView(null)}>Đóng</Button>}>
                    <img src={view.url} alt={view.doc.name} style={{ maxWidth: '100%', display: 'block', margin: '0 auto' }} />
                </Modal>
            )}
        </>
    );
}
