import React, { useEffect, useState } from 'react';

export function Badge({ tone = 'gray', children }) {
    return <span className={'badge badge-' + tone}>{children}</span>;
}

const TONE = {
    pending: 'amber', active: 'green', verified: 'green', approved: 'green', closed: 'gray', rejected: 'red', cancelled: 'gray',
    locked: 'red', lost: 'red', none: 'gray', open: 'blue', processing: 'amber', resolved: 'green', cleared: 'gray', confirmed: 'red',
    high: 'red', medium: 'amber', low: 'gray'
};
export function StatusBadge({ value, labels }) {
    return <Badge tone={TONE[value] || 'gray'}>{(labels && labels[value]) || value}</Badge>;
}

export function Button({ kind = 'default', small, ...props }) {
    return <button {...props} className={`btn btn-${kind}${small ? ' btn-sm' : ''} ${props.className || ''}`} />;
}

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

export function Empty({ children = 'Không có dữ liệu' }) {
    return <div className="empty">{children}</div>;
}

export function Loading() {
    return <div className="empty"><span className="spinner" /> Đang tải…</div>;
}

export function ErrorBox({ error }) {
    if (!error) return null;
    return <div className="alert alert-error">{error.message || String(error)}</div>;
}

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

/** Hộp nhập lý do (từ chối hồ sơ, khoá tài khoản...). */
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

/** Thông báo nhỏ góc màn hình sau thao tác thành công. */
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

/** Tải dữ liệu theo deps, có reload(). */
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

/** Biểu mẫu trong hộp thoại: tự lo trạng thái đang gửi và lỗi. */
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

export function Note({ tone = 'info', children }) {
    return <div className={'note note-' + tone}>{children}</div>;
}
