// Dữ liệu ban đầu: ngân hàng, tài khoản liên ngân hàng, 3 tài khoản của nhóm và lịch sử giao dịch.
// Chạy: npm run db:seed   (thêm --reset để xoá sạch dữ liệu cũ trước khi nạp)
require('dotenv').config();
const bcrypt = require('bcryptjs');
const crypto = require('crypto');
const { pool } = require('../src/db');
const ledger = require('../src/services/ledger');
const categories = require('../src/utils/categories');

const BANKS = [
    ['BAPP', 'Banking App', 'Ngân hàng số Banking App', 0],
    ['VCB', 'Vietcombank', 'Ngân hàng TMCP Ngoại thương Việt Nam', 1],
    ['BIDV', 'BIDV', 'Ngân hàng TMCP Đầu tư và Phát triển Việt Nam', 2],
    ['CTG', 'VietinBank', 'Ngân hàng TMCP Công Thương Việt Nam', 3],
    ['TCB', 'Techcombank', 'Ngân hàng TMCP Kỹ Thương Việt Nam', 4],
    ['MB', 'MB Bank', 'Ngân hàng TMCP Quân đội', 5],
    ['ACB', 'ACB', 'Ngân hàng TMCP Á Châu', 6],
    ['VPB', 'VPBank', 'Ngân hàng TMCP Việt Nam Thịnh Vượng', 7],
    ['TPB', 'TPBank', 'Ngân hàng TMCP Tiên Phong', 8]
];

const EXTERNAL = [
    ['VCB', '1023456789', 'TRẦN THỊ MAI'],
    ['VCB', '0071000654321', 'LÝ THANH TÙNG'],
    ['MB', '0909123456', 'LÊ QUỐC BẢO'],
    ['TCB', '1903668899', 'NGUYỄN MINH KHOA'],
    ['ACB', '2468013579', 'HOÀNG THU TRANG'],
    ['BIDV', '3110000123', 'ĐẶNG VĂN HÙNG'],
    ['CTG', '1001234567', 'NGÔ THỊ LAN'],
    ['VPB', '2203456789', 'BÙI GIA HUY'],
    ['TPB', '0412345678', 'PHAN MINH TÂM']
];

// Email nhận OTP lấy từ .env để không đưa email cá nhân lên git
const USERS = [
    {
        key: 'minh', name: 'VƯƠNG HUY MINH', phone: '0901234567', email: process.env.SEED_MINH_EMAIL || 'minh@example.com',
        password: process.env.SEED_PASSWORD || 'Bank@2026', account: '1029384756',
        dob: '2004-04-15', gender: 'Nam', idNumber: '079204001234', idIssued: '2021-08-10', address: 'TP. Thủ Đức, TP.HCM'
    },
    {
        key: 'duy', name: 'PHẠM BẢO DUY', phone: '0987654321', email: process.env.SEED_DUY_EMAIL || 'duy@example.com',
        password: process.env.SEED_PASSWORD || 'Bank@2026', account: '5566778890',
        dob: '2004-09-02', gender: 'Nam', idNumber: '075204005678', idIssued: '2021-06-22', address: 'Dĩ An, Bình Dương'
    },
    {
        key: 'nhi', name: 'THÁI HOÀNG NHI', phone: '0912345678', email: process.env.SEED_NHI_EMAIL || 'nhi@example.com',
        password: process.env.SEED_PASSWORD || 'Bank@2026', account: '1122334455',
        dob: '2004-12-20', gender: 'Nữ', idNumber: '080304009012', idIssued: '2022-01-15', address: 'Quận 7, TP.HCM'
    }
];
const PIN = process.env.SEED_PIN || '135790';

// Lịch sử giao dịch: [ngày giờ (giờ VN), loại, người gửi, người nhận / đơn vị, số tiền, nội dung]
const HISTORY = [
    ['2026-09-15 09:00', 'deposit', 'minh', null, 15000000, 'Nop tien mat tai quay'],
    ['2026-09-15 09:30', 'deposit', 'duy', null, 12000000, 'Nop tien mat tai quay'],
    ['2026-09-15 10:10', 'deposit', 'nhi', null, 9000000, 'Nop tien mat tai quay'],
    ['2026-09-20 14:05', 'savings', 'minh', 'TK-0064', 2000000, null],
    ['2026-10-01 08:00', 'deposit', 'minh', null, 4500000, 'Luong part-time thang 9'],
    ['2026-10-03 19:22', 'transfer', 'minh', 'nhi', 120000, 'tien an lau'],
    ['2026-10-05 12:40', 'external', 'minh', ['VCB', '1023456789'], 350000, 'gui tien sach'],
    ['2026-10-08 10:15', 'savings', 'minh', 'TK-0081', 5000000, null],
    ['2026-10-10 20:03', 'transfer', 'duy', 'minh', 200000, 'tra tien do an'],
    ['2026-10-12 11:30', 'transfer', 'nhi', 'duy', 85000, 'tra sua chieu'],
    ['2026-10-15 08:15', 'transfer', 'duy', 'minh', 150000, 'tra tien sach'],
    ['2026-10-15 10:24', 'transfer', 'minh', 'nhi', 45000, 'tra sua chieu'],
    ['2026-10-18 21:10', 'external', 'duy', ['MB', '0909123456'], 500000, 'chuyen tien nha'],
    ['2026-10-22 13:45', 'transfer', 'nhi', 'minh', 60000, 'com trua'],
    ['2026-10-28 09:05', 'transfer', 'minh', 'duy', 300000, 'gop tien do an NT118'],
    ['2026-10-28 09:20', 'transfer', 'nhi', 'duy', 300000, 'gop tien do an NT118'],
    ['2026-11-01 08:00', 'deposit', 'minh', null, 4500000, 'Luong part-time thang 10'],
    ['2026-11-03 18:30', 'external', 'nhi', ['ACB', '2468013579'], 250000, 'mua quan ao'],
    ['2026-11-05 12:15', 'transfer', 'duy', 'nhi', 55000, 'cafe sang'],
    ['2026-11-07 19:40', 'transfer', 'minh', 'duy', 90000, 'tien grab ve'],
    ['2026-11-09 11:00', 'transfer', 'nhi', 'minh', 110000, 'tra tien in tai lieu']
];

const BILLS = [
    // [chủ hoá đơn, dịch vụ, nhà cung cấp, mã KH, kỳ, nhãn, chỉ số, hạn, số tiền, đã trả trước đó?]
    ['minh', 'electric', 'EVN Hồ Chí Minh', 'PE0400123456', 'Tháng 9/2026', 'Điện tiêu thụ', '168 kWh', '2026-10-20', 389000, true],
    ['minh', 'electric', 'EVN Hồ Chí Minh', 'PE0400123456', 'Tháng 10/2026', 'Điện tiêu thụ', '176 kWh', '2026-11-20', 412000, false],
    ['minh', 'water', 'Cấp nước Thủ Đức', 'TD2401837', 'Tháng 10/2026', 'Nước tiêu thụ', '12 m³', '2026-11-25', 156000, false],
    ['minh', 'internet', 'Viettel', 'HCMFTTH0917', 'Tháng 11/2026', 'Gói cước', 'Home 150 Mbps', '2026-11-25', 220000, false],
    ['minh', 'tv', 'VTVcab', 'VC88213405', 'Tháng 11/2026', 'Gói cước', 'Gói Cơ bản', '2026-11-30', 99000, false],
    ['duy', 'electric', 'EVN Miền Trung', 'PC0512887612', 'Tháng 10/2026', 'Điện tiêu thụ', '142 kWh', '2026-11-18', 331000, false],
    ['duy', 'water', 'Cấp nước Bến Thành', 'BT2209914', 'Tháng 10/2026', 'Nước tiêu thụ', '9 m³', '2026-11-25', 118000, false],
    ['duy', 'internet', 'FPT Telecom', 'SGFPT220481', 'Tháng 11/2026', 'Gói cước', 'Giga 150 Mbps', '2026-11-25', 195000, false],
    ['nhi', 'electric', 'EVN Hồ Chí Minh', 'PE0400998877', 'Tháng 10/2026', 'Điện tiêu thụ', '121 kWh', '2026-11-20', 276000, false],
    ['nhi', 'water', 'Cấp nước Chợ Lớn', 'CL2307755', 'Tháng 10/2026', 'Nước tiêu thụ', '7 m³', '2026-11-25', 92000, false],
    ['nhi', 'tv', 'SCTV', 'SC77120456', 'Tháng 11/2026', 'Gói cước', 'Gói Nâng cao', '2026-11-30', 145000, false]
];

/** '2026-10-03 19:22' (giờ Việt Nam) → Date. */
function at(s) {
    return new Date(s.replace(' ', 'T') + ':00+07:00');
}

/**
 * Mã giao dịch cho dữ liệu mẫu, cùng dạng với mã thật (tiền tố + năm + ngày trong năm + 6 số) nhưng phần 6 số tính từ
 * số thứ tự thay vì ngẫu nhiên, để seed lần nào cũng ra đúng những mã đó.
 */
function code(prefix, when, i) {
    const start = new Date(when.getFullYear(), 0, 0);
    const doy = String(Math.floor((when - start) / 86400000)).padStart(3, '0');
    return `${prefix}${String(when.getFullYear()).slice(2)}${doy}${String(100000 + i * 7919 % 900000).slice(0, 6)}`;
}

/**
 * Lùi thời gian của giao dịch vừa ghi về đúng ngày giờ trong kịch bản. ledger.post luôn ghi "bây giờ", mà dữ liệu mẫu
 * cần trải ra mấy tháng để màn Lịch sử và Thống kê có cái để xem.
 */
async function stamp(c, tx, when) {
    await c.query('UPDATE transactions SET created_at = $1 WHERE id = $2', [when, tx.id]);
}

/**
 * Nạp dữ liệu mẫu trong 1 transaction (lỗi giữa chừng thì không để lại dữ liệu nửa vời): ngân hàng, tài khoản ở ngân
 * hàng khác để thử chuyển liên ngân hàng, 3 tài khoản của nhóm (đã eKYC sẵn), lịch sử giao dịch, sổ tiết kiệm, hoá
 * đơn.
 * Mọi giao dịch mẫu đều ghi qua ledger.post như giao dịch thật, nên số dư cuối cùng luôn khớp sổ cái chứ không phải
 * con số gõ tay.
 * CSDL đã có người dùng thì dừng, trừ khi chạy kèm --reset (xoá sạch rồi nạp lại).
 */
async function run() {
    const reset = process.argv.includes('--reset');
    const c = await pool.connect();
    try {
        await c.query('BEGIN');
        if (reset) {
            await c.query(`TRUNCATE bills, savings, notifications, recipients, otp_codes, sessions, transactions,
                accounts, users, external_accounts, banks RESTART IDENTITY CASCADE`);
            // Danh mục sản phẩm vay về lại 2 sản phẩm ban đầu (bỏ các sản phẩm đã thêm, trả lãi suất / kỳ hạn gốc)
            await c.query(`DELETE FROM loan_products WHERE key NOT IN ('consumer', 'business')`);
            await c.query(`UPDATE loan_products SET name = 'Vay tiêu dùng tín chấp', rate = 12, terms = '{6,12,24,36}', min_amount = 10000000,
                max_amount = 300000000, status = 'active', created_by = NULL, approved_by = NULL WHERE key = 'consumer'`);
            await c.query(`UPDATE loan_products SET name = 'Vay vốn kinh doanh', rate = 10.5, terms = '{12,24,36,60}', min_amount = 10000000,
                max_amount = 1000000000, status = 'active', created_by = NULL, approved_by = NULL WHERE key = 'business'`);
            await c.query(`ALTER SEQUENCE loan_product_seq RESTART WITH 3`);
        }
        const existing = await c.query('SELECT COUNT(*)::int AS n FROM users');
        if (existing.rows[0].n > 0 && !reset) {
            console.log('CSDL đã có dữ liệu, bỏ qua. Dùng "npm run db:seed -- --reset" nếu muốn nạp lại từ đầu.');
            await c.query('ROLLBACK');
            return;
        }

        for (const b of BANKS) {
            await c.query('INSERT INTO banks (code, short_name, full_name, sort_order) VALUES ($1,$2,$3,$4) ON CONFLICT DO NOTHING', b);
        }
        for (const e of EXTERNAL) {
            await c.query('INSERT INTO external_accounts (bank_code, account_no, holder_name) VALUES ($1,$2,$3) ON CONFLICT DO NOTHING', e);
        }

        const pinHash = await bcrypt.hash(PIN, 10);
        const users = {};
        for (const u of USERS) {
            const row = (await c.query(
                `INSERT INTO users (full_name, phone, email, password_hash, pin_hash, dob, gender, id_number, id_issued,
                    address, ekyc_status, created_at)
                 VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,'verified','2026-09-15T08:00:00+07:00') RETURNING *`,
                [u.name, u.phone, u.email, await bcrypt.hash(u.password, 10), pinHash, u.dob, u.gender, u.idNumber,
                    u.idIssued, u.address])).rows[0];
            const acc = (await c.query('INSERT INTO accounts (user_id, account_no) VALUES ($1, $2) RETURNING *',
                [row.id, u.account])).rows[0];
            users[u.key] = { ...row, acc };
        }

        let i = 0;
        for (const [when, kind, fromKey, to, amount, note] of HISTORY) {
            i++;
            const t = at(when);
            const from = users[fromKey];
            const acc = await ledger.lock(c, from.acc.id);
            if (kind === 'deposit') {
                const tx = await ledger.post(c, acc, {
                    code: code('FT', t, i), direction: 'in', amount, type: 'deposit', channel: 'system',
                    counterpartyName: note.startsWith('Luong') ? 'CONG TY TNHH SOFTWAY' : 'NOP TIEN TAI QUAY',
                    note, category: note.startsWith('Luong') ? 'Thu nhập' : 'Khác'
                });
                await stamp(c, tx, t);
            } else if (kind === 'savings') {
                const months = to === 'TK-0081' ? 6 : 3;
                const rate = months === 6 ? 5.2 : 4.5;
                await c.query(
                    `INSERT INTO savings (code, user_id, months, rate, amount, opened_at) VALUES ($1,$2,$3,$4,$5,$6)`,
                    [to, from.id, months, rate, amount, t]);
                const tx = await ledger.post(c, acc, {
                    code: code('TK', t, i), direction: 'out', amount, type: 'savings', channel: 'system',
                    counterpartyName: `SỔ TIẾT KIỆM ${to}`, counterpartyAccount: to,
                    note: `Mo so tiet kiem ${months} thang`, category: 'Tiết kiệm'
                });
                await stamp(c, tx, t);
            } else if (kind === 'external') {
                const [bank, no] = to;
                const holder = EXTERNAL.find((e) => e[0] === bank && e[1] === no)[2];
                const tx = await ledger.post(c, acc, {
                    code: code('FT', t, i), direction: 'out', amount, type: 'transfer', channel: 'napas247',
                    counterpartyName: holder, counterpartyAccount: no, counterpartyBank: bank,
                    note, category: categories.forTransfer(note, 'out')
                });
                await stamp(c, tx, t);
            } else {
                const dest = users[to];
                const destAcc = await ledger.lock(c, dest.acc.id);
                const ref = crypto.randomUUID();
                const txCode = code('FT', t, i);
                const out = await ledger.post(c, acc, {
                    code: txCode, direction: 'out', amount, type: 'transfer', channel: 'internal',
                    counterpartyName: dest.full_name, counterpartyAccount: dest.acc.account_no, counterpartyBank: 'BAPP',
                    note, category: categories.forTransfer(note, 'out'), transferRef: ref
                });
                const inn = await ledger.post(c, destAcc, {
                    code: txCode, direction: 'in', amount, type: 'transfer', channel: 'internal',
                    counterpartyName: from.full_name, counterpartyAccount: from.acc.account_no, counterpartyBank: 'BAPP',
                    note, category: categories.forTransfer(note, 'in'), transferRef: ref
                });
                await stamp(c, out, t);
                await stamp(c, inn, t);
            }
        }

        // Hoá đơn; hoá đơn tháng trước của Minh đã thanh toán qua app
        for (const [owner, service, provider, cust, period, label, usage, due, amount, paid] of BILLS) {
            const u = users[owner];
            const b = (await c.query(
                `INSERT INTO bills (service, provider, customer_code, owner_user_id, holder_name, address, period,
                    usage_label, usage, due_date, amount) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) RETURNING *`,
                [service, provider, cust, u.id, u.full_name, u.address, period, label, usage, due, amount])).rows[0];
            if (paid) {
                const t = at('2026-10-16 20:12');
                const acc = await ledger.lock(c, u.acc.id);
                const tx = await ledger.post(c, acc, {
                    code: code('BL', t, 99), direction: 'out', amount, type: 'bill', channel: 'system',
                    counterpartyName: provider, counterpartyAccount: cust,
                    note: `Tiền điện ${period.toLowerCase()} - ${cust}`, category: 'Hoá đơn'
                });
                await stamp(c, tx, t);
                await c.query('UPDATE bills SET paid_tx_id = $1, paid_at = $2 WHERE id = $3', [tx.id, t, b.id]);
            }
        }

        // Danh bạ đã lưu
        const save = (k, name, no, bank) => c.query(
            'INSERT INTO recipients (user_id, name, account_no, bank_code) VALUES ($1,$2,$3,$4) ON CONFLICT DO NOTHING',
            [users[k].id, name, no, bank]);
        await save('minh', 'PHẠM BẢO DUY', '5566778890', 'BAPP');
        await save('minh', 'THÁI HOÀNG NHI', '1122334455', 'BAPP');
        await save('minh', 'TRẦN THỊ MAI', '1023456789', 'VCB');
        await save('duy', 'VƯƠNG HUY MINH', '1029384756', 'BAPP');
        await save('duy', 'THÁI HOÀNG NHI', '1122334455', 'BAPP');
        await save('duy', 'LÊ QUỐC BẢO', '0909123456', 'MB');
        await save('nhi', 'VƯƠNG HUY MINH', '1029384756', 'BAPP');
        await save('nhi', 'PHẠM BẢO DUY', '5566778890', 'BAPP');

        // Thông báo chào mừng
        for (const k of Object.keys(users)) {
            await c.query(
                `INSERT INTO notifications (user_id, type, title, body, icon, read_at, created_at)
                 VALUES ($1, 'system', 'Xác thực CCCD thành công', 'Hạn mức chuyển tiền đã được nâng lên 200 triệu/ngày.',
                 'shield', now(), '2026-09-15T08:30:00+07:00')`, [users[k].id]);
        }

        await c.query('COMMIT');
        for (const k of Object.keys(users)) {
            const b = (await pool.query('SELECT balance FROM accounts WHERE id = $1', [users[k].acc.id])).rows[0].balance;
            console.log(`${users[k].full_name.padEnd(16)} SĐT ${users[k].phone}  TK ${users[k].acc.account_no}  số dư ${b.toLocaleString('de-DE')} VND`);
        }
        console.log('Đã nạp dữ liệu ban đầu.');
    } catch (e) {
        await c.query('ROLLBACK');
        throw e;
    } finally {
        c.release();
        await pool.end();
    }
}

run().catch((e) => {
    console.error(e);
    process.exit(1);
});
