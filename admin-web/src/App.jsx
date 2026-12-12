/**
 * Khung của web nội bộ: kiểm tra đăng nhập, menu bên trái (lọc theo quyền), thanh trên cùng, vùng nội dung của trang
 * đang chọn, và tự đăng xuất khi không thao tác.
 * Thêm 1 trang mới cần 3 chỗ: viết component trong pages/, thêm vào PAGES, thêm 1 dòng vào MENU kèm quyền cần có. Ai
 * không có quyền thì không thấy mục đó; còn API phía server vẫn tự kiểm tra quyền, ẩn menu chỉ là cho gọn giao diện.
 */
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { api, auth, setOnExpired } from './api.js';
import { can, setPermissions } from './session.js';
import { Toasts, Modal, Button, CatMark } from './ui.jsx';
import Icon from './icons.jsx';
import { go } from './route.js';
import Login from './pages/Login.jsx';
import Dashboard from './pages/Dashboard.jsx';
import Approvals from './pages/Approvals.jsx';
import Customers from './pages/Customers.jsx';
import Ekyc from './pages/Ekyc.jsx';
import Loans from './pages/Loans.jsx';
import Cards from './pages/Cards.jsx';
import Transactions from './pages/Transactions.jsx';
import Chats from './pages/Chats.jsx';
import Cases from './pages/Cases.jsx';
import Alerts from './pages/Alerts.jsx';
import Reports from './pages/Reports.jsx';
import Broadcast from './pages/Broadcast.jsx';
import Promotions from './pages/Promotions.jsx';
import LoanProducts from './pages/LoanProducts.jsx';
import Assistant from './pages/Assistant.jsx';
import Params from './pages/Params.jsx';
import Audit from './pages/Audit.jsx';
import Staff from './pages/Staff.jsx';
import Account from './pages/Account.jsx';

/**
 * Menu bên trái, chia nhóm. Mỗi mục: [đường dẫn, tên, icon, quyền cần có (1 trong các quyền, null = ai cũng thấy),
 * khoá đếm việc chờ]. Khoá đếm là tên trường trong todo của GET /dashboard, có số > 0 thì hiện huy hiệu đỏ cạnh mục.
 */
const MENU = [
    ['Công việc', [
        ['dashboard', 'Tổng quan', 'dashboard', null],
        ['approvals', 'Hàng chờ phê duyệt', 'check', ['approvals.decide', 'approvals.own'], 'approvals'],
    ]],
    ['Khách hàng', [
        ['customers', 'Hồ sơ khách hàng', 'users', ['customers.view']],
        ['ekyc', 'Định danh eKYC', 'id', ['ekyc.review'], 'ekyc'],
        ['chats', 'Hỗ trợ trực tuyến', 'chat', ['chat.handle'], 'chats'],
        ['cases', 'Tra soát, khiếu nại', 'case', ['cases.handle'], 'cases'],
    ]],
    ['Sản phẩm', [
        ['loans', 'Tín dụng', 'loan', ['loans.view'], 'loans'],
        ['loanproducts', 'Sản phẩm vay', 'sliders', ['loans.view']],
        ['cards', 'Thẻ', 'card', ['cards.view'], 'credit'],
        ['transactions', 'Giao dịch', 'swap', ['tx.view']],
        ['promotions', 'Chương trình ưu đãi', 'gift', ['promotions.view']],
    ]],
    ['Kiểm soát', [
        ['alerts', 'Giám sát giao dịch', 'alert', ['alerts.view'], 'alerts'],
        ['reports', 'Báo cáo, đối soát', 'report', ['reports.view']],
        ['broadcast', 'Thông báo hàng loạt', 'bell', ['broadcast.request']],
        ['assistant', 'Giám sát Trợ lý AI', 'chat', ['assistant.view']],
        ['params', 'Tham số hệ thống', 'sliders', ['params.view']],
        ['audit', 'Nhật ký kiểm toán', 'shield', ['audit.view']],
    ]],
    ['Hệ thống', [
        ['staff', 'Tài khoản nhân viên', 'key', ['staff.manage', 'logins.view']],
        ['account', 'Tài khoản của tôi', 'user', null],
    ]]
];

/** Đường dẫn → component của trang. */
const PAGES = { dashboard: Dashboard, approvals: Approvals, customers: Customers, ekyc: Ekyc, loans: Loans, cards: Cards, transactions: Transactions,
    chats: Chats, cases: Cases, alerts: Alerts, reports: Reports, broadcast: Broadcast, promotions: Promotions, loanproducts: LoanProducts, assistant: Assistant, params: Params, audit: Audit, staff: Staff, account: Account };

/**
 * Đọc trang hiện tại từ phần # của địa chỉ và tự cập nhật khi nó đổi. '#/customers/12' → ['customers', '12']; không
 * có gì thì về dashboard.
 */
function useRoute() {
    const read = () => (window.location.hash.replace(/^#\/?/, '') || 'dashboard').split('/');
    const [route, setRoute] = useState(read);
    useEffect(() => {
        const on = () => setRoute(read());
        window.addEventListener('hashchange', on);
        return () => window.removeEventListener('hashchange', on);
    }, []);
    return route;
}

/**
 * Tự đăng xuất khi không thao tác: mỗi lần bấm chuột, gõ phím, cuộn trang thì ghi lại thời điểm; mỗi giây tính xem đã
 * im lặng bao lâu. Còn 60 giây thì trả số giây còn lại để App hiện hộp "Bạn còn làm việc không?", hết giờ thì gọi
 * onTimeout.
 * Thời điểm thao tác cuối để trong useRef chứ không useState, vì nó đổi liên tục mà không cần vẽ lại giao diện.
 * Đây là đồng hồ phía trình duyệt cho tiện người dùng; server có đồng hồ riêng (15 phút) và mới là bên quyết định
 * phiên còn hay hết.
 */
function useIdle(minutes, active, onTimeout) {
    const [left, setLeft] = useState(null);
    const last = useRef(Date.now());
    useEffect(() => {
        if (!active) return undefined;
        const touch = () => { last.current = Date.now(); };
        const events = ['mousedown', 'keydown', 'scroll', 'touchstart'];
        events.forEach((e) => window.addEventListener(e, touch, { passive: true }));
        last.current = Date.now();
        const t = setInterval(() => {
            const remain = minutes * 60 - Math.floor((Date.now() - last.current) / 1000);
            if (remain <= 0) onTimeout();
            else setLeft(remain <= 60 ? remain : null);
        }, 1000);
        return () => {
            events.forEach((e) => window.removeEventListener(e, touch));
            clearInterval(t);
        };
    }, [minutes, active, onTimeout]);
    return [left, () => { last.current = Date.now(); setLeft(null); }];
}

/**
 * Component gốc. Mở trang lên mà đã có token (F5) thì hỏi /me để lấy lại thông tin nhân viên; token hỏng thì xoá và
 * hiện màn đăng nhập.
 * Trang được vẽ là mục ĐẦU TIÊN người này có quyền nếu đường dẫn đang gõ không tồn tại hoặc không có quyền, nên gõ
 * tay địa chỉ trang khác cũng không vào được.
 */
export default function App() {
    const [staff, setStaff] = useState(null);
    const [checking, setChecking] = useState(!!auth.token);
    const [notice, setNotice] = useState(null);
    const [counts, setCounts] = useState({});
    const [page, param] = useRoute();

    const enter = useCallback((s) => {
        setPermissions(s.permissions);
        setStaff(s);
    }, []);

    const leave = useCallback((message) => {
        auth.set(null);
        setPermissions([]);
        setStaff(null);
        setNotice(message || null);
    }, []);

    useEffect(() => {
        setOnExpired((message) => leave(message || 'Phiên làm việc đã hết hạn, vui lòng đăng nhập lại'));
        if (auth.token) api('/me').then(enter).catch(() => auth.set(null)).finally(() => setChecking(false));
    }, [enter, leave]);

    const logout = useCallback(async (message) => {
        await api('/auth/logout', { method: 'POST', body: {} }).catch(() => {});
        leave(typeof message === 'string' ? message : null);
    }, [leave]);

    const onIdle = useCallback(() => logout('Đã tự đăng xuất do không thao tác quá lâu'), [logout]);
    const [idleLeft, stay] = useIdle(staff ? staff.idleMinutes || 15 : 15, !!staff, onIdle);

    // Số việc đang chờ trên menu: cập nhật mỗi 20 giây (không tính là thao tác của người dùng)
    useEffect(() => {
        if (!staff) return undefined;
        const load = () => api('/dashboard', { background: true }).then((d) => setCounts(d.todo || {})).catch(() => {});
        load();
        const t = setInterval(load, 20000);
        return () => clearInterval(t);
    }, [staff, page]);

    if (checking) return null;
    if (!staff) return <Login notice={notice} onLogin={(s) => { setNotice(null); enter(s); go('dashboard'); }} />;

    const groups = MENU.map(([name, items]) => [name, items.filter((m) => !m[3] || can(...m[3]))]).filter(([, items]) => items.length);
    const allowed = groups.flatMap(([, items]) => items);
    const current = allowed.find((m) => m[0] === page) || allowed[0];
    const Page = PAGES[current[0]];
    const stay2 = async () => {
        stay();
        await api('/me').catch(() => {});   // báo máy chủ là vẫn đang làm việc
    };

    return (
        <div className="layout">
            <aside className="side">
                <div className="brand">
                    <div className="logo"><CatMark /></div>
                    <div>
                        <b>Banking App</b>
                        <small>Hệ thống vận hành nội bộ</small>
                    </div>
                </div>
                <nav>
                    {groups.map(([name, items]) => (
                        <div key={name} className="nav-group">
                            <div className="nav-title">{name}</div>
                            {items.map(([key, label, icon, , countKey]) => (
                                <a key={key} href={'#/' + key} className={'nav' + (current[0] === key ? ' nav-on' : '')}>
                                    <span className="nav-icon"><Icon name={icon} size={16} /></span>
                                    <span>{label}</span>
                                    {countKey && counts[countKey] > 0 && <span className="nav-count">{counts[countKey]}</span>}
                                </a>
                            ))}
                        </div>
                    ))}
                </nav>
            </aside>
            <main className="main">
                <header className="topbar">
                    <h1>{current[1]}</h1>
                    <div className="top-right">
                        <span className="today">{new Date().toLocaleDateString('vi-VN', { weekday: 'long', day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Asia/Ho_Chi_Minh' })}</span>
                        <a className="who" href="#/account" title="Tài khoản của tôi">
                            <div className="avatar">{staff.fullName.split(' ').slice(-1)[0][0].toUpperCase()}</div>
                            <div>
                                <b>{staff.fullName}</b>
                                <small>{staff.roleName}</small>
                            </div>
                        </a>
                        <button className="btn btn-sm" onClick={() => logout()}><Icon name="logout" size={15} /> Đăng xuất</button>
                    </div>
                </header>
                <div className="content">
                    <Page param={param} staff={staff} counts={counts} />
                </div>
            </main>
            {idleLeft !== null && (
                <Modal title="Bạn còn làm việc không?" onClose={stay2} footer={<>
                    <Button onClick={() => logout()}>Đăng xuất</Button>
                    <Button kind="primary" onClick={stay2}>Tiếp tục làm việc</Button>
                </>}>
                    Phiên làm việc sẽ tự kết thúc sau <b>{idleLeft} giây</b> nữa vì không có thao tác.
                </Modal>
            )}
            <Toasts />
        </div>
    );
}
