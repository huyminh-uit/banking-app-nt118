/**
 * Hỗ trợ trực tuyến: nhân viên trả lời tin nhắn khách gửi từ màn Hỗ trợ trên app. Bên trái là danh sách hội thoại,
 * bên phải là khung chat của hội thoại đang chọn (#/chats/<userId>).
 * Không dùng WebSocket: trang hỏi server định kỳ (danh sách 5 giây, tin nhắn 3 giây). Các request này gắn background:
 * true để không bị tính là thao tác, nếu không thì cứ để mở trang chat là phiên không bao giờ tự hết hạn.
 */
import React, { useEffect, useRef, useState } from 'react';
import { api, imageUrl } from '../api.js';
import { go } from '../route.js';
import { ago, dateTime } from '../format.js';
import { Card, Empty, ErrorBox, Button, Tabs, Confirm, Modal, toast } from '../ui.jsx';

/**
 * Ảnh khách gửi trong chat. Cần token nên tải về dạng blob rồi mới hiện, giống ảnh eKYC. 3 trạng thái của src: null =
 * đang tải, '' = tải lỗi, còn lại là đường dẫn blob.
 */
function ChatImage({ id }) {
    const [src, setSrc] = useState(null);
    const [zoom, setZoom] = useState(false);
    useEffect(() => {
        let url;
        imageUrl('/chats/images/' + id).then((u) => { url = u; setSrc(u); }).catch(() => setSrc(''));
        return () => url && URL.revokeObjectURL(url);
    }, [id]);
    if (src === null) return <span className="spinner" />;
    if (!src) return <span className="muted">Không tải được ảnh</span>;
    return (
        <>
            <img className="chat-img" src={src} alt="Ảnh khách gửi" onClick={() => setZoom(true)} />
            {zoom && <Modal title="Ảnh khách gửi" wide onClose={() => setZoom(false)}><img src={src} alt="" className="photo-full" /></Modal>}
        </>
    );
}

/** Câu trả lời soạn sẵn, bấm là gửi luôn. */
const QUICK = [
    'Dạ em chào anh/chị, em có thể hỗ trợ gì ạ?',
    'Anh/chị vui lòng cho em xin số tài khoản và thời gian giao dịch ạ.',
    'Em đã ghi nhận, bộ phận liên quan sẽ xử lý trong 24 giờ làm việc ạ.',
    'Cảm ơn anh/chị đã liên hệ Banking App ạ.'
];

/**
 * Khung chat với 1 khách. Chỉ hỏi tin MỚI: last giữ id tin nhắn cuối đã có, mỗi 3 giây gọi ?after=<id đó> rồi nối
 * thêm vào danh sách, không tải lại cả cuộc trò chuyện.
 * last để trong useRef vì hàm load nằm trong setInterval; nếu dùng state thì hàm đó cứ thấy mãi giá trị lúc mới tạo
 * và sẽ tải trùng tin.
 * Tin mình vừa gửi được thêm vào ngay từ câu trả lời của POST và đẩy last lên, để lượt hỏi kế tiếp không lấy lại
 * chính tin đó. Enter để gửi, Shift+Enter xuống dòng.
 */
function Thread({ userId, onChanged }) {
    const [items, setItems] = useState([]);
    const [text, setText] = useState('');
    const [error, setError] = useState(null);
    const [closing, setClosing] = useState(false);
    const last = useRef(0);
    const box = useRef(null);

    useEffect(() => {
        last.current = 0;
        setItems([]);
        let alive = true;
        const load = () => api(`/chats/${userId}/messages?after=${last.current}`, { background: true }).then((r) => {
            if (!alive || !r.items.length) return;
            last.current = r.items[r.items.length - 1].id;
            setItems((x) => [...x, ...r.items]);
        }).catch(setError);
        load();
        const t = setInterval(load, 3000);
        return () => { alive = false; clearInterval(t); };
    }, [userId]);

    useEffect(() => {
        if (box.current) box.current.scrollTop = box.current.scrollHeight;
    }, [items.length]);

    const send = async (body) => {
        if (!body.trim()) return;
        setText('');
        try {
            const m = await api(`/chats/${userId}/messages`, { method: 'POST', body: { body } });
            last.current = Math.max(last.current, m.id);
            setItems((x) => [...x, m]);
            onChanged();
        } catch (e) {
            setError(e);
        }
    };

    return (
        <div className="thread">
            <div className="thread-head">
                <a href={'#/customers/' + userId}>Xem hồ sơ khách hàng ›</a>
                <Button small onClick={() => setClosing(true)}>Kết thúc hội thoại</Button>
            </div>
            <ErrorBox error={error} />
            <div className="messages" ref={box}>
                {items.map((m) => (
                    <div key={m.id} className={'msg msg-' + m.sender}>
                        <div className="bubble">{m.hasImage ? <ChatImage id={m.id} /> : m.body}</div>
                        <span className="msg-meta">{m.sender === 'staff' ? `NV ${m.staffName} · ` : m.sender === 'system' ? 'Hệ thống · ' : ''}{dateTime(m.createdAt)}</span>
                    </div>
                ))}
            </div>
            <div className="quick">{QUICK.map((q) => <button key={q} className="chip" onClick={() => send(q)}>{q.slice(0, 34)}…</button>)}</div>
            <form className="composer" onSubmit={(e) => { e.preventDefault(); send(text); }}>
                <textarea rows={2} placeholder="Nhập câu trả lời… (Enter để gửi, Shift+Enter xuống dòng)" value={text} maxLength={1000}
                    onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(text); } }} />
                <Button kind="primary">Gửi</Button>
            </form>
            {closing && <Confirm title="Kết thúc hội thoại" message="Khách sẽ nhận lời cảm ơn và cuộc trò chuyện chuyển sang mục Đã kết thúc. Khách nhắn lại thì tự mở lại." confirmText="Kết thúc"
                onClose={() => setClosing(false)} onConfirm={async () => { await api(`/chats/${userId}/close`, { method: 'POST', body: {} }); toast('Đã kết thúc hội thoại'); onChanged(); go('chats'); }} />}
        </div>
    );
}

/**
 * Danh sách hội thoại (đang mở / đã kết thúc), tự làm mới mỗi 5 giây. n là số tăng lên khi khung chat có thay đổi
 * (vừa trả lời, vừa kết thúc) để danh sách tải lại ngay chứ không chờ đủ 5 giây.
 */
export default function Chats({ param }) {
    const [status, setStatus] = useState('open');
    const [list, setList] = useState([]);
    const [error, setError] = useState(null);
    const [n, setN] = useState(0);
    useEffect(() => {
        let alive = true;
        const load = () => api('/chats?status=' + status, { background: true }).then((r) => alive && setList(r.items)).catch(setError);
        load();
        const t = setInterval(load, 5000);
        return () => { alive = false; clearInterval(t); };
    }, [status, n]);
    const current = param ? Number(param) : null;
    const who = list.find((t) => t.userId === current);
    return (
        <Card className="chat-card">
            <div className="chat">
                <div className="chat-list">
                    <Tabs value={status} onChange={setStatus} items={[['open', 'Đang mở'], ['closed', 'Đã kết thúc']]} />
                    <ErrorBox error={error} />
                    {list.length === 0 ? <Empty>Không có hội thoại</Empty> : list.map((t) => (
                        <a key={t.userId} href={'#/chats/' + t.userId} className={'chat-item' + (t.userId === current ? ' chat-on' : '')}>
                            <div className="chat-top"><b>{t.fullName}</b><span className="muted small">{ago(t.lastMessageAt)}</span></div>
                            <div className="chat-last">
                                <span className="ellipsis">{t.lastSender === 'staff' ? 'Bạn: ' : ''}{t.lastBody}</span>
                                {t.unread > 0 && <span className="nav-count">{t.unread}</span>}
                            </div>
                        </a>
                    ))}
                </div>
                <div className="chat-main">
                    {current ? <>
                        <h3 className="chat-title">{who ? `${who.fullName} · ${who.phone}` : 'Khách hàng #' + current}</h3>
                        <Thread userId={current} onChanged={() => setN((x) => x + 1)} />
                    </> : <Empty>Chọn một hội thoại để trả lời khách</Empty>}
                </div>
            </div>
        </Card>
    );
}
