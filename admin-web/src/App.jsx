import React, { useEffect, useState } from 'react';
import { api, auth, setOnExpired } from './api.js';
import { Toasts } from './ui.jsx';
import Icon from './icons.jsx';
import { go } from './route.js';
import Login from './pages/Login.jsx';
import Dashboard from './pages/Dashboard.jsx';
import Customers from './pages/Customers.jsx';
import Ekyc from './pages/Ekyc.jsx';
import Loans from './pages/Loans.jsx';
import Cards from './pages/Cards.jsx';
import Transactions from './pages/Transactions.jsx';
import Chats from './pages/Chats.jsx';
import Broadcast from './pages/Broadcast.jsx';
import Staff from './pages/Staff.jsx';

const MENU = [
    ['dashboard', 'Tổng quan', 'dashboard'],
    ['customers', 'Khách hàng', 'users'],
    ['ekyc', 'Duyệt eKYC', 'id', 'ekyc'],
    ['loans', 'Khoản vay', 'loan', 'loans'],
    ['cards', 'Thẻ', 'card', 'credit'],
    ['transactions', 'Giao dịch', 'swap'],
    ['chats', 'Hỗ trợ khách hàng', 'chat', 'chats'],
    ['broadcast', 'Gửi thông báo', 'bell'],
    ['staff', 'Nhân viên & nhật ký', 'shield']
];

/** Đường dẫn dạng #/customers/12 */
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


export default function App() {
    const [staff, setStaff] = useState(null);
    const [checking, setChecking] = useState(!!auth.token);
    const [counts, setCounts] = useState({});
    const [page, param] = useRoute();

    useEffect(() => {
        setOnExpired(() => {
            auth.set(null);
            setStaff(null);
        });
        if (auth.token) {
            api('/me').then(setStaff).catch(() => auth.set(null)).finally(() => setChecking(false));
        }
    }, []);

    // Số việc đang chờ (hiện trên menu), cập nhật mỗi 20 giây
    useEffect(() => {
        if (!staff) return undefined;
        const load = () => api('/dashboard').then((d) => setCounts(d.pending)).catch(() => {});
        load();
        const t = setInterval(load, 20000);
        return () => clearInterval(t);
    }, [staff, page]);

    if (checking) return null;
    if (!staff) return <Login onLogin={(s) => { setStaff(s); go('dashboard'); }} />;

    const logout = () => {
        auth.set(null);
        setStaff(null);
    };
    const pages = { dashboard: Dashboard, customers: Customers, ekyc: Ekyc, loans: Loans, cards: Cards, transactions: Transactions,
        chats: Chats, broadcast: Broadcast, staff: Staff };
    const Page = pages[page] || Dashboard;
    const title = (MENU.find((m) => m[0] === page) || MENU[0])[1];

    return (
        <div className="layout">
            <aside className="side">
                <div className="brand">
                    <div className="logo">B</div>
                    <div>
                        <b>Banking App</b>
                        <small>Hệ thống quản trị</small>
                    </div>
                </div>
                <nav>
                    {MENU.map(([key, label, icon, countKey]) => (
                        <a key={key} href={'#/' + key} className={'nav' + (page === key ? ' nav-on' : '')}>
                            <span className="nav-icon"><Icon name={icon} /></span>
                            <span>{label}</span>
                            {countKey && counts[countKey] > 0 && <span className="nav-count">{counts[countKey]}</span>}
                        </a>
                    ))}
                </nav>
                <div className="side-foot">
                    <div className="who">
                        <div className="avatar">{staff.fullName.split(' ').slice(-1)[0][0].toUpperCase()}</div>
                        <div>
                            <b>{staff.fullName}</b>
                            <small>{staff.role === 'admin' ? 'Quản trị viên' : 'Nhân viên'}</small>
                        </div>
                    </div>
                    <button className="btn btn-ghost btn-sm" onClick={logout}><Icon name="logout" size={16} /> Đăng xuất</button>
                </div>
            </aside>
            <main className="main">
                <header className="topbar">
                    <h1>{title}</h1>
                    <span className="today">{new Date().toLocaleDateString('vi-VN', { weekday: 'long', day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Asia/Ho_Chi_Minh' })}</span>
                </header>
                <div className="content">
                    <Page param={param} staff={staff} counts={counts} />
                </div>
            </main>
            <Toasts />
        </div>
    );
}
