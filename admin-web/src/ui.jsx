/**
 * Các thành phần giao diện dùng chung cho mọi trang của web nội bộ: nhãn trạng thái, nút, thẻ nội dung, hộp thoại,
 * phân trang, thông báo góc màn hình, và hook useLoad để tải dữ liệu.
 * Trang nào cũng ghép từ mấy thứ này nên giao diện đồng nhất; muốn đổi kiểu nút hay hộp thoại thì sửa ở đây (và
 * style.css) là đổi toàn bộ.
 */
import React, { useEffect, useState } from 'react';

/** Nhãn màu nhỏ. tone: gray, green, amber, red, blue (ứng với lớp .badge-... trong style.css). */
export function Badge({ tone = 'gray', children }) {
    return <span className={'badge badge-' + tone}>{children}</span>;
}

/**
 * Mã trạng thái → màu nhãn. Dùng chung cho mọi loại (eKYC, khoản vay, thẻ, phiếu tra soát, cảnh báo) vì các mã trùng
 * tên thì cùng ý nghĩa; mã không có ở đây ra màu xám.
 */
const TONE = {
    pending: 'amber', active: 'green', verified: 'green', approved: 'green', closed: 'gray', rejected: 'red', cancelled: 'gray',
    locked: 'red', lost: 'red', none: 'gray', open: 'blue', processing: 'amber', resolved: 'green', cleared: 'gray', confirmed: 'red',
    high: 'red', medium: 'amber', low: 'gray'
};
/** Nhãn trạng thái: màu lấy từ TONE, chữ lấy từ bảng labels truyền vào (EKYC, LOAN, CARD... trong format.js). */
export function StatusBadge({ value, labels }) {
    return <Badge tone={TONE[value] || 'gray'}>{(labels && labels[value]) || value}</Badge>;
}

/**
 * Nút bấm. kind: default, primary, danger. Mọi thuộc tính khác (onClick, disabled...) chuyển thẳng xuống thẻ button.
 */
export function Button({ kind = 'default', small, ...props }) {
    return <button {...props} className={`btn btn-${kind}${small ? ' btn-sm' : ''} ${props.className || ''}`} />;
}

/** Khung nội dung có tiêu đề, bên phải tiêu đề đặt được nút (actions). */
export function Card({ title, actions, children, className = '' }) {
    return (
        <section className={'card ' + className}>
            {(title || actions) && (
                <header className="card-head">
                    <h3>{title}</h3>
                    <div className="card-actions">{actions}</div>
                </header>
            )}
            <div className="card-body">{children}</div>
        </section>
    );
}

/** Dòng chữ mờ khi danh sách trống. */
export function Empty({ children = 'Không có dữ liệu' }) {
    return <div className="empty">{children}</div>;
}

/** Vòng xoay "Đang tải…". */
export function Loading() {
    return <div className="empty"><span className="spinner" /> Đang tải…</div>;
}

/**
 * Hộp báo lỗi màu đỏ, không có lỗi thì không vẽ gì. Nhận thẳng đối tượng lỗi bắt được (ApiError có message tiếng Việt
 * từ server).
 */
export function ErrorBox({ error }) {
    if (!error) return null;
    return <div className="alert alert-error">{error.message || String(error)}</div>;
}

/**
 * Bảng 2 cột "tên trường – giá trị" cho trang chi tiết. items là mảng [tên, giá trị]; phần tử false / null bị bỏ qua
 * nên viết được điều kiện ngay trong mảng: can('x') && ['Số dư', ...]. Giá trị trống hiện dấu gạch.
 */
export function Rows({ items }) {
    return (
        <dl className="rows">
            {items.filter(Boolean).map(([k, val]) => (
                <React.Fragment key={k}>
                    <dt>{k}</dt>
                    <dd>{val === null || val === undefined || val === '' ? '—' : val}</dd>
                </React.Fragment>
            ))}
        </dl>
    );
}

/**
 * Hộp thoại. Đóng bằng nút ×, phím Esc, hoặc bấm ra vùng tối bên ngoài.
 * Dùng onMouseDown chứ không onClick cho vùng tối: nếu dùng onClick thì bôi đen chữ trong ô nhập rồi lỡ thả chuột ra
 * ngoài cũng làm đóng hộp, mất nội dung đang gõ.
 */
export function Modal({ title, onClose, children, footer, wide }) {
    useEffect(() => {
        const esc = (e) => e.key === 'Escape' && onClose();
        window.addEventListener('keydown', esc);
        return () => window.removeEventListener('keydown', esc);
    }, [onClose]);
    return (
        <div className="modal-back" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
            <div className={'modal' + (wide ? ' modal-wide' : '')} role="dialog" aria-modal="true">
                <header className="modal-head">
                    <h3>{title}</h3>
                    <button className="icon-btn" onClick={onClose} aria-label="Đóng">×</button>
                </header>
                <div className="modal-body">{children}</div>
                {footer && <footer className="modal-foot">{footer}</footer>}
            </div>
        </div>
    );
}

/**
 * Hộp nhập lý do (từ chối hồ sơ, khoá tài khoản...). Bắt buộc có lý do vì lý do được ghi vào nhật ký kiểm toán và
 * nhiều khi gửi cho khách. presets là các lý do hay dùng, bấm là điền sẵn.
 * onSubmit chạy xong mới đóng hộp; nếu server báo lỗi thì hiện lỗi ngay trong hộp và giữ nguyên nội dung để sửa.
 */
export function ReasonModal({ title, label = 'Lý do', confirmText = 'Xác nhận', danger = true, presets = [], intro, onSubmit, onClose }) {
    const [reason, setReason] = useState('');
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const submit = async () => {
        if (!reason.trim()) return setError(new Error('Vui lòng nhập ' + label.toLowerCase()));
        setBusy(true);
        setError(null);
        try {
            await onSubmit(reason.trim());
            onClose();
        } catch (e) {
            setError(e);
            setBusy(false);
        }
    };
    return (
        <Modal title={title} onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind={danger ? 'danger' : 'primary'} disabled={busy} onClick={submit}>{busy ? 'Đang xử lý…' : confirmText}</Button>
        </>}>
            <ErrorBox error={error} />
            {intro && <p className="muted">{intro}</p>}
            {presets.length > 0 && (
                <div className="chips">
                    {presets.map((p) => <button key={p} className="chip" onClick={() => setReason(p)}>{p}</button>)}
                </div>
            )}
            <label className="field">
                <span>{label}</span>
                <textarea rows={3} value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} autoFocus />
            </label>
        </Modal>
    );
}

/** Hộp hỏi lại trước thao tác quan trọng. Trong lúc đang gửi thì khoá nút để khỏi bấm 2 lần. */
export function Confirm({ title, message, confirmText = 'Đồng ý', onConfirm, onClose, kind = 'primary' }) {
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    return (
        <Modal title={title} onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind={kind} disabled={busy} onClick={async () => {
                setBusy(true);
                try {
                    await onConfirm();
                    onClose();
                } catch (e) {
                    setError(e);
                    setBusy(false);
                }
            }}>{busy ? 'Đang xử lý…' : confirmText}</Button>
        </>}>
            <ErrorBox error={error} />
            <div>{message}</div>
        </Modal>
    );
}

/** Dãy thẻ chuyển nội dung. items: [khoá, tên, số đếm (không bắt buộc)]. */
export function Tabs({ value, onChange, items }) {
    return (
        <div className="tabs" role="tablist">
            {items.map(([key, label, count]) => (
                <button key={key} role="tab" aria-selected={value === key} className={'tab' + (value === key ? ' tab-on' : '')} onClick={() => onChange(key)}>
                    {label}{count ? <span className="tab-count">{count}</span> : null}
                </button>
            ))}
        </div>
    );
}

/** Phân trang; chỉ có 1 trang thì ẩn. */
export function Pager({ page, total, limit = 20, onChange }) {
    const pages = Math.max(1, Math.ceil(total / limit));
    if (pages <= 1) return null;
    return (
        <div className="pager">
            <span>{total.toLocaleString('vi-VN')} kết quả</span>
            <Button small disabled={page <= 1} onClick={() => onChange(page - 1)}>‹ Trước</Button>
            <span>Trang {page}/{pages}</span>
            <Button small disabled={page >= pages} onClick={() => onChange(page + 1)}>Sau ›</Button>
        </div>
    );
}

/**
 * Thông báo nhỏ góc màn hình sau thao tác thành công, tự biến mất sau 3 giây.
 * Trang nào cũng gọi được toast('...') như 1 hàm thường mà không cần truyền props: component Toasts (App đặt 1 lần ở
 * cuối khung) lúc được vẽ sẽ gán hàm thêm thông báo của nó vào biến pushToast, toast() chỉ việc gọi qua biến đó.
 */
let pushToast = () => {};
export function toast(msg) { pushToast(msg); }
export function Toasts() {
    const [items, setItems] = useState([]);
    useEffect(() => {
        pushToast = (msg) => {
            const id = Math.random();
            setItems((x) => [...x, { id, msg }]);
            setTimeout(() => setItems((x) => x.filter((t) => t.id !== id)), 3000);
        };
    }, []);
    return <div className="toasts">{items.map((t) => <div key={t.id} className="toast">{t.msg}</div>)}</div>;
}

/**
 * Hook tải dữ liệu, trang nào cũng dùng: const { data, error, loading, reload } = useLoad(() => api('/loans'),
 * [tab]). Tự tải lại khi deps đổi; reload() để tải lại sau khi vừa thao tác xong.
 * Biến alive để bỏ qua kết quả về trễ: người dùng đổi bộ lọc liên tục thì request cũ có thể về sau request mới, không
 * chặn thì bảng hiện dữ liệu của bộ lọc cũ.
 */
export function useLoad(fn, deps = []) {
    const [state, setState] = useState({ data: null, error: null, loading: true });
    const [n, setN] = useState(0);
    useEffect(() => {
        let alive = true;
        setState((s) => ({ ...s, loading: true }));
        fn().then((data) => alive && setState({ data, error: null, loading: false }))
            .catch((error) => alive && setState({ data: null, error, loading: false }));
        return () => { alive = false; };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [...deps, n]);
    return { ...state, reload: () => setN((x) => x + 1) };
}

/** Ô số liệu ở đầu trang. */
export function Stat({ label, value, sub, tone, href }) {
    const body = <>
        <span className="stat-label">{label}</span>
        <span className={'stat-value' + (tone ? ' tone-' + tone : '')}>{value}</span>
        {sub && <span className="stat-sub">{sub}</span>}
    </>;
    return href ? <a className="stat stat-link" href={href}>{body}</a> : <div className="stat">{body}</div>;
}

/**
 * Biểu mẫu trong hộp thoại: lo sẵn trạng thái đang gửi và hiện lỗi, trang chỉ cần đưa các ô nhập (children) và hàm
 * onSubmit. onSubmit ném lỗi thì hộp không đóng.
 */
export function FormModal({ title, confirmText = 'Gửi', kind = 'primary', wide, onSubmit, onClose, children }) {
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    return (
        <Modal title={title} wide={wide} onClose={onClose} footer={<>
            <Button onClick={onClose}>Huỷ</Button>
            <Button kind={kind} disabled={busy} onClick={async () => {
                setBusy(true);
                setError(null);
                try {
                    await onSubmit();
                    onClose();
                } catch (e) {
                    setError(e);
                    setBusy(false);
                }
            }}>{busy ? 'Đang xử lý…' : confirmText}</Button>
        </>}>
            <ErrorBox error={error} />
            {children}
        </Modal>
    );
}

/** Khung ghi chú / lưu ý trong trang. tone: info (mặc định), warn, ok. */
export function Note({ tone = 'info', children }) {
    return <div className={'note note-' + tone}>{children}</div>;
}

/**
 * Logo hình mèo của Banking App (cùng nét với biểu tượng app Android). Đặt bên trong ô .logo, tự co giãn theo ô.
 * Mặc định là mèo trắng cho ô nền hồng; pink = true là mèo hồng cho ô nền trắng (cột trái trang đăng nhập).
 */
export function CatMark({ pink = false }) {
    const head = pink ? '#C85A7E' : '#FFFFFF', face = pink ? '#FFFFFF' : '#8E3558', nose = pink ? '#FBE3EA' : '#E8769B';
    const round = { strokeLinecap: 'round', strokeLinejoin: 'round' };
    return (
        <svg viewBox="20 30 68 50" aria-label="Banking App">
            <path d="M34.5,53L36,35.5L50.5,45z" fill={head} stroke={head} strokeWidth="3" {...round} />
            <path d="M73.5,53L72,35.5L57.5,45z" fill={head} stroke={head} strokeWidth="3" {...round} />
            <path d="M32,59a22,17.5 0 1,0 44,0a22,17.5 0 1,0 -44,0z" fill={head} />
            <path d="M38.6,47.2L39.2,40.4L45.2,44.6z" fill="#F4B4C9" stroke="#F4B4C9" strokeWidth="1.2" {...round} />
            <path d="M69.4,47.2L68.8,40.4L62.8,44.6z" fill="#F4B4C9" stroke="#F4B4C9" strokeWidth="1.2" {...round} />
            <path d="M43.7,58a2.3,3.1 0 1,0 4.6,0a2.3,3.1 0 1,0 -4.6,0z" fill={face} />
            <path d="M59.7,58a2.3,3.1 0 1,0 4.6,0a2.3,3.1 0 1,0 -4.6,0z" fill={face} />
            <path d="M52.2,64L55.8,64L54,66.2z" fill={nose} stroke={nose} strokeWidth="1.1" {...round} />
            <path d="M54,66.6Q54,70.2 50.4,69.6M54,66.6Q54,70.2 57.6,69.6" fill="none" stroke={face} strokeWidth="1.3" {...round} />
            <path d="M30.5,60L23,58.6M30.5,64L23,65.4M77.5,60L85,58.6M77.5,64L85,65.4" fill="none" stroke={head} strokeWidth="1.4" {...round} />
        </svg>
    );
}
