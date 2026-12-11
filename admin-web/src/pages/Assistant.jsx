/**
 * Giám sát Trợ lý AI. Người giám sát không đọc từng dòng hỏi đáp của mọi khách (vừa không xuể, vừa không cần thiết):
 * - #/assistant: 4 số liệu 7 ngày + danh sách KHÁCH cần xem lại (mặc định là khách có câu trả lời bị chê). Danh sách
 *   chỉ có số đếm, không có nội dung hỏi đáp.
 * - #/assistant/12: hội thoại của khách 12 với trợ lý. Mỗi lần mở server ghi 1 dòng vào nhật ký kiểm toán.
 * Chỉ xem, không có thao tác nào lên dữ liệu. Hội thoại tự xoá sau số ngày server quy định (retentionDays).
 * Phía server: phần "Giám sát Trợ lý AI" trong backend/src/admin/ops.js.
 */
import React, { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { dateTime, ago, money } from '../format.js';
import { Card, Button, Loading, ErrorBox, Empty, Badge, Tabs, Pager, Stat, Note, toast, useLoad } from '../ui.jsx';
import Icon from '../icons.jsx';

/** Nguồn của câu trả lời → [màu nhãn, chữ hiển thị]. */
const SOURCE = { openrouter: ['blue', 'LLM · OpenRouter'], gemini: ['blue', 'LLM · Gemini'], rules: ['gray', 'Quy tắc'] };

/** 0,8 giây */
const seconds = (ms) => (ms / 1000).toFixed(1).replace('.', ',') + ' giây';

/**
 * Hội thoại của 1 khách với trợ lý, vẽ như khung chat: câu hỏi của khách bên trái, câu trả lời của trợ lý bên phải
 * kèm nguồn trả lời và đánh giá của khách. Server trả mới nhất trước, 50 lượt mỗi lần; ở đây đảo lại để đọc từ trên
 * xuống theo thời gian. "Xem các lượt cũ hơn" gọi tiếp với ?before=<id cũ nhất đang có> rồi nối vào đầu danh sách.
 * older giữ các lượt đã tải thêm; lần tải đầu nằm trong data của useLoad. Tải xong lần đầu thì cuộn khung xuống cuối
 * để thấy các lượt mới nhất trước, giống mở một cuộc chat.
 */
function Thread({ id }) {
    const { data: d, error, loading } = useLoad(() => api('/assistant/customers/' + id), [id]);
    const [older, setOlder] = useState({ items: [], hasMore: null });
    const [busy, setBusy] = useState(false);
    const box = useRef(null);
    useEffect(() => {
        if (box.current) box.current.scrollTop = box.current.scrollHeight;
    }, [d]);
    if (loading && !d) return <Loading />;
    if (error) return <ErrorBox error={error} />;
    const items = [...d.items, ...older.items];
    const hasMore = older.hasMore === null ? d.hasMore : older.hasMore;
    const more = async () => {
        setBusy(true);
        try {
            const r = await api(`/assistant/customers/${id}?before=${items[items.length - 1].id}`);
            setOlder({ items: [...older.items, ...r.items], hasMore: r.hasMore });
        } catch (e) {
            toast(e.message);
        } finally {
            setBusy(false);
        }
    };
    const c = d.customer;
    return (
        <>
            <a className="back" href="#/assistant">‹ Giám sát Trợ lý AI</a>
            <Card title={`Hội thoại với Trợ lý AI · ${c.fullName}`} actions={<a href={'#/customers/' + c.id}>Xem hồ sơ khách hàng ›</a>}>
                <Note tone="warn">Lần mở hội thoại này đã được ghi vào nhật ký kiểm toán kèm tên bạn. Chỉ dùng nội dung để rà soát chất lượng trả lời của trợ lý.</Note>
                <div className="stats stats-inline">
                    <Stat label="Số điện thoại" value={<span className="mono">{c.phone}</span>} />
                    <Stat label="Lượt hỏi đang lưu" value={money(d.summary.questions)} sub={`tự xoá sau ${d.retentionDays} ngày`} />
                    <Stat label="Khách đánh giá chưa hữu ích" value={d.summary.unhelpful} tone={d.summary.unhelpful ? 'red' : undefined} />
                    <Stat label="Trả lời theo quy tắc" value={d.summary.byRules} />
                </div>
                {items.length === 0 ? <Empty>Khách này chưa hỏi trợ lý lần nào (hoặc hội thoại đã quá hạn lưu)</Empty> : (
                    <div className="messages qa" ref={box}>
                        {hasMore && <Button small disabled={busy} onClick={more}>{busy ? 'Đang tải…' : 'Xem các lượt cũ hơn'}</Button>}
                        {[...items].reverse().map((l) => (
                            <React.Fragment key={l.id}>
                                <div className="msg msg-user">
                                    <div className="bubble">{l.question}</div>
                                    <span className="msg-meta">Khách hỏi · {dateTime(l.createdAt)}</span>
                                </div>
                                <div className={'msg msg-bot' + (l.helpful === false ? ' msg-bad' : '')}>
                                    <div className="bubble">{l.answer}{l.actions && <div className="muted small">Gợi ý mở màn hình: {l.actions}</div>}</div>
                                    <span className="msg-meta">
                                        <Badge tone={(SOURCE[l.source] || SOURCE.rules)[0]}>{(SOURCE[l.source] || [0, l.source])[1]}</Badge> {seconds(l.ms)}
                                        {l.helpful === true && <> · <Badge tone="green">Khách: hữu ích</Badge></>}
                                        {l.helpful === false && <> · <Badge tone="red">Khách: chưa hữu ích</Badge></>}
                                    </span>
                                </div>
                            </React.Fragment>
                        ))}
                    </div>
                )}
            </Card>
        </>
    );
}

/**
 * Trang chính: số liệu 7 ngày và danh sách khách cần xem lại.
 * q là chữ đang gõ trong ô tìm, query là bộ lọc đã áp dụng (bấm Tìm mới gọi API). Tên tìm gần đúng, còn số điện
 * thoại phải gõ đủ số vì server chỉ so khớp nguyên số. rated là số lượt khách có bấm đánh giá, làm mẫu số cho tỉ lệ
 * hữu ích.
 */
function Overview() {
    const [q, setQ] = useState('');
    const [query, setQuery] = useState({ filter: 'bad', days: 7, q: '' });
    const [page, setPage] = useState(1);
    const { data: d, error, loading } = useLoad(
        () => api(`/assistant?filter=${query.filter}&days=${query.days}&q=${encodeURIComponent(query.q)}&page=${page}`), [query, page]);
    const set = (patch) => { setPage(1); setQuery({ ...query, ...patch }); };
    const s = d && d.stats;
    const rated = s ? s.helpful + s.unhelpful : 0;
    return (
        <>
            <ErrorBox error={error} />
            {d && !d.provider && <Note tone="warn">Máy chủ chưa cấu hình khoá LLM (OPENROUTER_API_KEY hoặc GEMINI_API_KEY trong .env) nên Trợ lý AI đang trả lời theo bộ quy tắc soạn sẵn.</Note>}
            {s && (
                <div className="stats">
                    <Stat label="Lượt hỏi 7 ngày" value={money(s.total)} sub={s.customers + ' khách hàng'} />
                    <Stat label="Trả lời bằng LLM" value={s.total ? Math.round(s.byLlm * 100 / s.total) + '%' : '—'} sub={d.provider ? `${d.provider} · ${d.model}` : 'chưa cấu hình'} />
                    <Stat label="Khách đánh giá hữu ích" value={rated ? Math.round(s.helpful * 100 / rated) + '%' : '—'} sub={`${s.helpful} có · ${s.unhelpful} không`} tone={s.unhelpful > s.helpful ? 'red' : undefined} />
                    <Stat label="Thời gian trả lời" value={seconds(s.avgMs)} sub="trung bình" />
                </div>
            )}
            <Card title="Khách hàng cần xem lại">
                <Note>Danh sách chỉ có số đếm, không có nội dung hỏi đáp. Bấm vào một khách để xem hội thoại của người đó với trợ lý; mỗi lần mở đều được ghi nhật ký kiểm toán.
                    {d && <> Hội thoại tự xoá sau {d.retentionDays} ngày.</>}</Note>
                <Tabs value={query.filter} onChange={(filter) => set({ filter })}
                    items={[['bad', 'Có câu trả lời bị chê'], ['rules', 'Có câu trả lời theo quy tắc'], ['all', 'Tất cả khách đã hỏi']]} />
                <form className="filters" onSubmit={(e) => { e.preventDefault(); set({ q: q.trim() }); }}>
                    <input placeholder="Họ tên, hoặc số điện thoại (nhập đủ số)" value={q} onChange={(e) => setQ(e.target.value)} />
                    <select value={query.days} onChange={(e) => set({ days: Number(e.target.value) })}>
                        <option value={7}>7 ngày gần đây</option><option value={30}>30 ngày gần đây</option><option value={90}>90 ngày gần đây</option>
                    </select>
                    <Button kind="primary"><Icon name="search" size={15} /> Tìm</Button>
                </form>
                {loading && !d ? <Loading /> : d && d.items.length === 0 ? (
                    <Empty>{query.q ? 'Không có khách nào khớp' : query.filter === 'bad' ? 'Không có khách nào chê câu trả lời trong khoảng thời gian này' : 'Chưa có lượt hỏi nào'}</Empty>
                ) : d && (
                    <>
                        <table className="table">
                            <thead><tr><th>Khách hàng</th><th>Số điện thoại</th><th className="num">Lượt hỏi</th><th className="num">Chưa hữu ích</th>
                                <th className="num">Trả lời theo quy tắc</th><th>Hỏi gần nhất</th></tr></thead>
                            <tbody>{d.items.map((c) => (
                                <tr key={c.userId} className="clickable" onClick={() => { window.location.hash = '#/assistant/' + c.userId; }}>
                                    <td><b>{c.fullName}</b></td>
                                    <td className="mono">{c.phone}</td>
                                    <td className="num">{c.questions}</td>
                                    <td className="num">{c.unhelpful > 0 ? <Badge tone="red">{c.unhelpful}</Badge> : '—'}</td>
                                    <td className="num">{c.byRules || '—'}</td>
                                    <td><span title={dateTime(c.lastAt)}>{ago(c.lastAt)}</span></td>
                                </tr>
                            ))}</tbody>
                        </table>
                        <Pager page={page} total={d.total} limit={30} onChange={setPage} />
                    </>
                )}
            </Card>
        </>
    );
}

/** #/assistant là trang chính, #/assistant/12 là hội thoại của khách 12 (key để đổi khách thì bỏ hết dữ liệu khách cũ). */
export default function Assistant({ param }) {
    return param ? <Thread key={param} id={param} /> : <Overview />;
}
