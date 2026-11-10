const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const { money } = require('../utils/format');
const { bad } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

// Tháng theo giờ Việt Nam: offset 0 = tháng này, -1 = tháng trước...
function monthRange(offset) {
    const now = new Date(Date.now() + 7 * 3600 * 1000);
    const y = now.getUTCFullYear();
    const m = now.getUTCMonth() + offset;
    const start = new Date(Date.UTC(y, m, 1) - 7 * 3600 * 1000);
    const end = new Date(Date.UTC(y, m + 1, 1) - 7 * 3600 * 1000);
    const label = new Date(Date.UTC(y, m, 1));
    return { start, end, month: label.getUTCMonth() + 1, year: label.getUTCFullYear() };
}

async function monthStats(accountId, offset) {
    const r = monthRange(offset);
    const cats = await db.query(
        `SELECT category, SUM(amount) AS total, COUNT(*)::int AS count FROM transactions
         WHERE account_id = $1 AND direction = 'out' AND type <> 'savings' AND created_at >= $2 AND created_at < $3
         GROUP BY category ORDER BY total DESC`, [accountId, r.start, r.end]);
    const inc = await db.query(
        `SELECT COALESCE(SUM(amount), 0) AS total FROM transactions
         WHERE account_id = $1 AND direction = 'in' AND type <> 'savings' AND created_at >= $2 AND created_at < $3`,
        [accountId, r.start, r.end]);
    const spent = cats.rows.reduce((s, c) => s + c.total, 0);
    return { ...r, spent, income: inc.rows[0].total, categories: cats.rows };
}

/** Số liệu dùng chung cho thẻ ngân sách, nhận xét và trả lời câu hỏi. */
async function context(user) {
    const acc = (await db.query('SELECT id, balance FROM accounts WHERE user_id = $1', [user.id])).rows[0];
    const cur = await monthStats(acc.id, 0);
    const prev = [await monthStats(acc.id, -1), await monthStats(acc.id, -2), await monthStats(acc.id, -3)];
    const withData = prev.filter((p) => p.spent > 0);
    const avg = withData.length ? Math.round(withData.reduce((s, p) => s + p.spent, 0) / withData.length) : 0;
    // Ngân sách gợi ý = trung bình 3 tháng trước, làm tròn lên 100.000
    const budget = avg > 0 ? Math.ceil(avg / 100000) * 100000 : 0;
    const nowVN = new Date(Date.now() + 7 * 3600 * 1000);
    const daysInMonth = new Date(Date.UTC(cur.year, cur.month, 0)).getUTCDate();
    const savings = await db.query("SELECT COALESCE(SUM(amount), 0) AS total FROM savings WHERE user_id = $1 AND status = 'open'", [user.id]);
    return {
        balance: acc.balance, cur, prev: prev[0], avg, budget,
        today: nowVN.getUTCDate(), daysLeft: daysInMonth - nowVN.getUTCDate(), savings: savings.rows[0].total
    };
}

function insightsOf(c) {
    const items = [];
    const top = c.cur.categories[0];
    if (top) {
        const pct = Math.round(top.total * 100 / c.cur.spent);
        const prevCat = c.prev.categories.find((x) => x.category === top.category);
        let desc = `${money(top.total)} VND (${pct}% tổng chi), ${top.count} giao dịch.`;
        if (prevCat && prevCat.total > 0) {
            const d = Math.round((top.total - prevCat.total) * 100 / prevCat.total);
            desc += d >= 0 ? ` Tăng ${d}% so với tháng trước.` : ` Giảm ${-d}% so với tháng trước.`;
        }
        items.push({ kind: 'trend', title: `${top.category} chiếm nhiều nhất`, desc });
    } else {
        items.push({ kind: 'check', title: 'Chưa có khoản chi', desc: 'Tháng này bạn chưa có giao dịch chi tiêu nào.' });
    }
    const bill = c.cur.categories.find((x) => x.category === 'Hoá đơn');
    const prevBill = c.prev.categories.find((x) => x.category === 'Hoá đơn');
    if (bill) {
        const same = prevBill && Math.abs(bill.total - prevBill.total) <= prevBill.total * 0.15;
        items.push({
            kind: same ? 'check' : 'trend', title: same ? 'Hoá đơn ổn định' : 'Hoá đơn thay đổi',
            desc: `Đã trả ${money(bill.total)} VND tiền hoá đơn` + (prevBill ? `, tháng trước ${money(prevBill.total)} VND.` : '.')
        });
    }
    const spare = c.cur.income - c.cur.spent;
    if (spare >= 1000000) {
        const amount = Math.floor(spare / 2 / 100000) * 100000;
        items.push({
            kind: 'savings', title: 'Gợi ý tiết kiệm',
            desc: `Tháng này dư ${money(spare)} VND. Gửi ${money(amount)} VND kỳ hạn 3 tháng (4,5%/năm) được lãi khoảng ${money(Math.round(amount * 0.045 / 4))} VND.`
        });
    } else if (c.budget > 0 && c.cur.spent > c.budget) {
        items.push({ kind: 'trend', title: 'Vượt ngân sách', desc: `Đã chi ${money(c.cur.spent)} / ${money(c.budget)} VND, vượt ${money(c.cur.spent - c.budget)} VND.` });
    } else {
        items.push({ kind: 'savings', title: 'Gợi ý tiết kiệm', desc: 'Sổ tiết kiệm online từ 1 triệu, lãi suất đến 5,8%/năm với kỳ hạn 12 tháng.' });
    }
    return items;
}

router.get('/', wrap(async (req, res) => {
    const c = await context(req.user);
    res.json({
        month: c.cur.month, year: c.cur.year, today: c.today, daysLeft: c.daysLeft,
        spent: c.cur.spent, income: c.cur.income, budget: c.budget, average3Months: c.avg,
        items: insightsOf(c)
    });
}));

// ---------- Hỏi đáp ----------

function plain(s) {
    return String(s).normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').toLowerCase();
}

/** Trả lời theo quy tắc dựa trên số liệu thật (dùng khi chưa cấu hình Gemini hoặc Gemini lỗi). */
function ruleAnswer(q, c) {
    const s = plain(q);
    const top = c.cur.categories.slice(0, 3).map((x) => `${x.category} ${money(x.total)}`).join(', ');
    if (s.includes('thang sau') || s.includes('ngan sach') || s.includes('bao nhieu')) {
        if (!c.avg) return `Chưa đủ dữ liệu các tháng trước. Tháng này bạn đã chi ${money(c.cur.spent)} VND.`;
        const target = Math.round(c.avg * 0.9 / 100000) * 100000;
        return `3 tháng gần đây bạn chi trung bình ${money(c.avg)} VND/tháng. Tháng sau nên đặt ngân sách khoảng `
            + `${money(target)} VND (giảm 10%)` + (top ? `, chú ý các khoản lớn nhất tháng này: ${top}.` : '.');
    }
    if (s.includes('an uong') || s.includes('tra sua') || s.includes('cafe') || s.includes('meo')) {
        const food = c.cur.categories.find((x) => x.category === 'Ăn uống');
        if (!food) return 'Tháng này chưa có khoản chi ăn uống nào được ghi nhận.';
        return `Tháng này ăn uống hết ${money(food.total)} VND qua ${food.count} giao dịch. Giảm 1/4 số lần mua đồ uống `
            + `và tự nấu vài bữa trưa mỗi tuần có thể bớt khoảng ${money(Math.round(food.total * 0.25 / 1000) * 1000)} VND.`;
    }
    if (s.includes('tiet kiem') || s.includes('so ') || s.includes('gui')) {
        const spare = Math.max(0, c.cur.income - c.cur.spent);
        return `Số dư hiện tại ${money(c.balance)} VND, đang gửi tiết kiệm ${money(c.savings)} VND. `
            + (spare > 0 ? `Tháng này thu nhiều hơn chi ${money(spare)} VND, có thể gửi thêm một phần vào sổ 6 tháng (5,2%/năm).`
                : 'Tháng này chi nhiều hơn thu, nên giữ lại tiền trong tài khoản thanh toán.');
    }
    if (s.includes('so du') || s.includes('con bao')) {
        return `Số dư tài khoản thanh toán hiện tại là ${money(c.balance)} VND.`;
    }
    return `Tháng ${c.cur.month} bạn đã chi ${money(c.cur.spent)} VND, tiền vào ${money(c.cur.income)} VND`
        + (top ? `. Chi nhiều nhất: ${top}.` : '.') + ' Bạn có thể hỏi: "Tháng sau nên chi bao nhiêu?"';
}

async function geminiAnswer(q, c) {
    const key = process.env.GEMINI_API_KEY;
    if (!key) return null;
    const model = process.env.GEMINI_MODEL || 'gemini-2.0-flash';
    const data = {
        thang: `${c.cur.month}/${c.cur.year}`, so_du: c.balance, tong_chi_thang_nay: c.cur.spent,
        tong_thu_thang_nay: c.cur.income, chi_theo_danh_muc: c.cur.categories,
        tong_chi_thang_truoc: c.prev.spent, trung_binh_3_thang: c.avg, dang_gui_tiet_kiem: c.savings,
        lai_suat_tiet_kiem: '1 tháng 3%, 3 tháng 4,5%, 6 tháng 5,2%, 12 tháng 5,8%/năm'
    };
    const prompt = 'Bạn là trợ lý tài chính của ứng dụng Banking App. Trả lời ngắn gọn (tối đa 4 câu), bằng tiếng Việt, '
        + 'chỉ dựa trên số liệu JSON sau (đơn vị VND), không bịa số liệu khác.\n'
        + `Số liệu: ${JSON.stringify(data)}\nCâu hỏi: ${q}`;
    try {
        const ctrl = new AbortController();
        const timer = setTimeout(() => ctrl.abort(), 12000);
        const r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${key}`, {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, signal: ctrl.signal,
            body: JSON.stringify({ contents: [{ parts: [{ text: prompt }] }] })
        });
        clearTimeout(timer);
        if (!r.ok) return null;
        const j = await r.json();
        const text = j.candidates && j.candidates[0] && j.candidates[0].content
            && j.candidates[0].content.parts && j.candidates[0].content.parts.map((p) => p.text).join('').trim();
        return text || null;
    } catch (e) {
        return null;
    }
}

router.post('/ask', wrap(async (req, res) => {
    const q = v.str(req.body.question).slice(0, 300);
    if (!q) throw bad('EMPTY_QUESTION', 'Nhập câu hỏi');
    const c = await context(req.user);
    const ai = await geminiAnswer(q, c);
    res.json({ answer: ai || ruleAnswer(q, c), source: ai ? 'gemini' : 'rules' });
}));

module.exports = { router };
