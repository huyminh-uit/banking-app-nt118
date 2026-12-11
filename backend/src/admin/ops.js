/** Vận hành hằng ngày: tra cứu giao dịch, hỗ trợ khách qua chat, đề nghị gửi thông báo hàng loạt, giám sát Trợ lý AI. */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const ledger = require('../services/ledger');
const push = require('../services/push');
const uploads = require('../services/uploads');
const chat = require('../routes/chat');
const assistant = require('../routes/assistant');
const llm = require('../services/llm');
const approvals = require('./approvals');
const { can } = require('./rbac');
const { page, intParam, maskPhone, sendCsv, log } = require('./util');
const { bad, notFound } = require('../utils/errors');
const { wrap } = require('../middleware/error');

const router = express.Router();

// ===================== Giao dịch =====================

/**
 * Ghép điều kiện lọc giao dịch từ query (từ khoá, loại, chiều, khoảng ngày, số tiền tối thiểu, khách hàng). Trả về
 * phần FROM ... WHERE và mảng tham số, dùng chung cho cả xem danh sách lẫn xuất CSV để 2 nơi luôn ra cùng tập kết
 * quả.
 */
function txFilter(req) {
    const params = [];
    const where = [];
    const add = (sql, val) => {
        params.push(val);
        where.push(sql.replace('?', '$' + params.length));
    };
    const qs = v.str(req.query.q);
    if (qs) {
        params.push(`%${qs}%`);
        const i = params.length;
        where.push(`(t.code ILIKE $${i} OR t.note ILIKE $${i} OR t.counterparty_name ILIKE $${i} OR u.full_name ILIKE $${i} OR a.account_no LIKE $${i})`);
    }
    if (req.query.type) add('t.type = ?', v.str(req.query.type));
    if (['in', 'out'].includes(req.query.direction)) add('t.direction = ?', req.query.direction);
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.from || '')) add('t.created_at >= ?', `${req.query.from}T00:00:00+07:00`);
    if (/^\d{4}-\d{2}-\d{2}$/.test(req.query.to || '')) add('t.created_at <= ?', `${req.query.to}T23:59:59.999+07:00`);
    if (req.query.min) add('t.amount >= ?', Number(req.query.min) || 0);
    if (req.query.userId) add('u.id = ?', intParam(req.query.userId));
    const w = where.length ? 'WHERE ' + where.join(' AND ') : '';
    return { params, base: `FROM transactions t JOIN accounts a ON a.id = t.account_id JOIN users u ON u.id = a.user_id ${w}` };
}

// GET /admin/transactions — tra cứu giao dịch toàn hệ thống, kèm tổng tiền vào / ra của TOÀN BỘ kết quả lọc (không
// chỉ trang đang xem)
router.get('/transactions', can('tx.view'), wrap(async (req, res) => {
    const { limit, offset } = page(req, 30);
    const { params, base } = txFilter(req);
    const sum = (await db.query(`SELECT COUNT(*)::int AS n, COALESCE(SUM(t.amount) FILTER (WHERE t.direction = 'in'), 0)::bigint AS tin,
        COALESCE(SUM(t.amount) FILTER (WHERE t.direction = 'out'), 0)::bigint AS tout ${base}`, params)).rows[0];
    const r = await db.query(`SELECT t.*, u.full_name, u.id AS user_id, a.account_no ${base} ORDER BY t.id DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({ items: r.rows.map((t) => ({ ...ledger.toJson(t), userId: t.user_id, fullName: t.full_name, accountNo: t.account_no })),
        total: sum.n, totalIn: sum.tin, totalOut: sum.tout });
}));

// Xuất sao kê theo bộ lọc (tối đa 5.000 dòng), có ghi nhật ký vì là dữ liệu khách hàng
router.get('/transactions/export', can('tx.view'), wrap(async (req, res) => {
    const { params, base } = txFilter(req);
    const r = await db.query(`SELECT t.*, u.full_name, a.account_no ${base} ORDER BY t.id DESC LIMIT 5000`, params);
    await log(req, 'EXPORT_TRANSACTIONS', null, `${r.rows.length} dòng · bộ lọc ${JSON.stringify(req.query).slice(0, 300)}`);
    sendCsv(res, `giao-dich-${new Date().toISOString().slice(0, 10)}.csv`,
        ['Mã giao dịch', 'Thời gian', 'Số tài khoản', 'Khách hàng', 'Chiều', 'Số tiền', 'Số dư sau', 'Loại', 'Kênh', 'Đối ứng', 'TK đối ứng', 'Ngân hàng', 'Nội dung'],
        r.rows.map((t) => [t.code, new Date(t.created_at).toLocaleString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }), t.account_no, t.full_name,
            t.direction === 'in' ? 'Ghi có' : 'Ghi nợ', t.amount, t.balance_after, t.type, t.channel, t.counterparty_name, t.counterparty_account,
            t.counterparty_bank, t.note]));
}));

// ===================== Chat hỗ trợ =====================

// GET /admin/chats?status= — các cuộc trò chuyện, mới nhắn xếp trước, kèm tin cuối và số tin chưa đọc
router.get('/chats', can('chat.handle'), wrap(async (req, res) => {
    const status = req.query.status === 'closed' ? 'closed' : 'open';
    const r = await db.query(`SELECT t.*, u.full_name, u.phone,
        (SELECT body FROM chat_messages m WHERE m.user_id = t.user_id ORDER BY id DESC LIMIT 1) AS last_body,
        (SELECT sender FROM chat_messages m WHERE m.user_id = t.user_id ORDER BY id DESC LIMIT 1) AS last_sender
        FROM chat_threads t JOIN users u ON u.id = t.user_id WHERE t.status = $1 ORDER BY t.last_message_at DESC LIMIT 100`, [status]);
    res.json({ items: r.rows.map((t) => ({ userId: t.user_id, fullName: t.full_name, phone: maskPhone(t.phone), status: t.status,
        unread: t.unread_staff, lastMessageAt: t.last_message_at, lastBody: t.last_body, lastSender: t.last_sender })) });
}));

// GET /admin/chats/images/:id — ảnh khách gửi trong chat. Khai báo trước route /chats/:userId/... để "images" không
// bị hiểu là 1 userId
router.get('/chats/images/:id', can('chat.handle'), wrap(async (req, res) => {
    const r = await db.query('SELECT image_path FROM chat_messages WHERE id = $1', [intParam(req.params.id)]);
    if (!r.rows.length || !r.rows[0].image_path) throw notFound('Không tìm thấy ảnh');
    res.set('Cache-Control', 'private, no-store');
    res.sendFile(uploads.resolve(r.rows[0].image_path));
}));

// GET /admin/chats/:userId/messages?after= — tin nhắn của 1 khách (web hỏi định kỳ), mở ra là coi như đã đọc
router.get('/chats/:userId/messages', can('chat.handle'), wrap(async (req, res) => {
    const userId = intParam(req.params.userId);
    const r = await db.query('SELECT * FROM chat_messages WHERE user_id = $1 AND id > $2 ORDER BY id LIMIT 300', [userId, intParam(req.query.after)]);
    await db.query('UPDATE chat_threads SET unread_staff = 0 WHERE user_id = $1', [userId]);
    res.json({ items: r.rows.map(chat.msgJson) });
}));

// POST /admin/chats/:userId/messages — nhân viên trả lời. Khách chỉ thấy TÊN GỌI của nhân viên (từ cuối trong họ
// tên). Gửi luôn thông báo đẩy loại chat mà không chờ kết quả, đẩy lỗi cũng không làm hỏng việc gửi tin
router.post('/chats/:userId/messages', can('chat.handle'), wrap(async (req, res) => {
    const userId = intParam(req.params.userId);
    const body = v.str(req.body.body);
    if (!body) throw bad('EMPTY_MESSAGE', 'Nhập nội dung tin nhắn');
    if (body.length > 1000) throw bad('MESSAGE_TOO_LONG', 'Tin nhắn tối đa 1000 ký tự');
    const t = await db.query('SELECT 1 FROM chat_threads WHERE user_id = $1', [userId]);
    if (!t.rows.length) throw notFound('Không tìm thấy cuộc trò chuyện');
    const name = req.staff.full_name.split(' ').slice(-1)[0];
    const m = (await db.query(`INSERT INTO chat_messages (user_id, sender, staff_id, staff_name, body) VALUES ($1, 'staff', $2, $3, $4) RETURNING *`,
        [userId, req.staff.id, name, body])).rows[0];
    await db.query(`UPDATE chat_threads SET staff_id = $2, last_message_at = now(), unread_user = unread_user + 1, status = 'open' WHERE user_id = $1`,
        [userId, req.staff.id]);
    push.sendToUser(userId, { title: `Nhân viên ${name} đã trả lời`, body: body.slice(0, 150), data: { type: 'chat' } }).catch(() => {});
    res.status(201).json(chat.msgJson(m));
}));

// POST /admin/chats/:userId/close — kết thúc cuộc trò chuyện (khách nhắn lại thì tự mở lại)
router.post('/chats/:userId/close', can('chat.handle'), wrap(async (req, res) => {
    const userId = intParam(req.params.userId);
    await db.query(`INSERT INTO chat_messages (user_id, sender, body) VALUES ($1, 'system', 'Cuộc trò chuyện đã kết thúc. Cảm ơn bạn đã liên hệ Banking App!')`, [userId]);
    await db.query(`UPDATE chat_threads SET status = 'closed', unread_staff = 0 WHERE user_id = $1`, [userId]);
    await log(req, 'CLOSE_CHAT', 'user:' + userId);
    res.json({ ok: true });
}));

// ===================== Thông báo hàng loạt (phải được duyệt nội dung trước khi gửi) =====================

// POST /admin/notifications/broadcast — ĐỀ NGHỊ gửi thông báo cho toàn bộ khách hàng. Chưa gửi gì cả: chỉ tạo yêu cầu
// chờ kiểm soát viên duyệt, duyệt xong hệ thống mới chèn thông báo cho từng khách
router.post('/notifications/broadcast', can('broadcast.request'), wrap(async (req, res) => {
    const title = v.str(req.body.title).slice(0, 100);
    const body = v.str(req.body.body).slice(0, 300);
    if (!title || !body) throw bad('MISSING_FIELDS', 'Nhập tiêu đề và nội dung');
    const type = req.body.type === 'system' ? 'system' : 'promo';
    const n = (await db.query(`SELECT COUNT(*)::int AS n FROM users WHERE status = 'active'`)).rows[0].n;
    const a = await approvals.create(req, {
        type: 'broadcast', level: 'supervisor', summary: `Gửi thông báo "${title}" tới ${n} khách hàng`,
        payload: { title, body, type }, note: v.str(req.body.note).slice(0, 300) || null
    });
    res.status(201).json({ approvalCode: a.code, recipients: n });
}));

// ===================== Giám sát Trợ lý AI =====================
// Người giám sát không đọc từng dòng hỏi đáp của mọi khách. Trang chỉ đưa số liệu tổng và danh sách KHÁCH cần xem lại
// (không kèm nội dung); muốn đọc hội thoại của ai thì mở riêng người đó, và lần mở ấy bị ghi nhật ký kiểm toán.

// GET /assistant — 4 số liệu 7 ngày + danh sách khách đã hỏi trợ lý, gộp theo khách.
// ?filter=bad (mặc định: khách có câu bị chê) | rules (có câu trả lời bằng bộ quy tắc) | all
// ?days=7 | 30 | 90   ?q=tên (gõ một phần) hoặc số điện thoại (phải đủ số)   ?page=
// Danh sách chỉ có số đếm và thời gian, KHÔNG có câu hỏi / câu trả lời, số điện thoại đã che.
router.get('/assistant', can('assistant.view'), wrap(async (req, res) => {
    const { limit, offset } = page(req, 30);
    const filter = ['bad', 'rules', 'all'].includes(req.query.filter) ? req.query.filter : 'bad';
    const days = [7, 30, 90].includes(Number(req.query.days)) ? Number(req.query.days) : 7;
    const stats = (await db.query(`SELECT COUNT(*)::int AS total, COUNT(*) FILTER (WHERE source <> 'rules')::int AS by_llm,
        COUNT(*) FILTER (WHERE helpful)::int AS helpful, COUNT(*) FILTER (WHERE helpful = false)::int AS unhelpful,
        COUNT(DISTINCT user_id)::int AS customers, COALESCE(ROUND(AVG(ms)), 0)::int AS avg_ms
        FROM assistant_logs WHERE created_at > now() - interval '7 days'`)).rows[0];

    const params = [days];
    let who = '';
    const q = v.str(req.query.q).slice(0, 60);
    if (q) {
        // Tên thì tìm gần đúng, số điện thoại phải gõ đủ: không cho dò số bằng cách gõ vài số đầu
        params.push(`%${q}%`, q);
        who = 'AND (u.full_name ILIKE $2 OR u.phone = $3)';
    }
    const having = filter === 'bad' ? 'HAVING COUNT(*) FILTER (WHERE l.helpful = false) > 0'
        : filter === 'rules' ? `HAVING COUNT(*) FILTER (WHERE l.source = 'rules') > 0` : '';
    const grouped = `FROM assistant_logs l JOIN users u ON u.id = l.user_id
        WHERE l.created_at > now() - make_interval(days => $1) ${who}
        GROUP BY l.user_id, u.full_name, u.phone ${having}`;
    const total = (await db.query(`SELECT COUNT(*)::int AS n FROM (SELECT 1 ${grouped}) t`, params)).rows[0].n;
    // Khách bị chê nhiều lên đầu, cùng số thì ai hỏi gần đây hơn đứng trước
    const r = await db.query(`SELECT l.user_id, u.full_name, u.phone, COUNT(*)::int AS questions,
        COUNT(*) FILTER (WHERE l.helpful = false)::int AS unhelpful, COUNT(*) FILTER (WHERE l.source = 'rules')::int AS by_rules,
        MAX(l.created_at) AS last_at ${grouped}
        ORDER BY unhelpful DESC, last_at DESC LIMIT ${limit} OFFSET ${offset}`, params);
    res.json({
        provider: llm.provider(), model: process.env.OPENROUTER_API_KEY ? (process.env.OPENROUTER_MODEL || 'openrouter/free') : (process.env.GEMINI_MODEL || null),
        retentionDays: assistant.RETENTION_DAYS, filter, days,
        stats: { total: stats.total, byLlm: stats.by_llm, helpful: stats.helpful, unhelpful: stats.unhelpful, customers: stats.customers, avgMs: stats.avg_ms },
        items: r.rows.map((c) => ({ userId: c.user_id, fullName: c.full_name, phone: maskPhone(c.phone), questions: c.questions,
            unhelpful: c.unhelpful, byRules: c.by_rules, lastAt: c.last_at })),
        total
    });
}));

// GET /assistant/customers/:id — hội thoại của 1 khách với trợ lý, 50 lượt mỗi lần, mới nhất trước (?before=<id> để
// lấy các lượt cũ hơn). Mỗi lần gọi ghi 1 dòng VIEW_ASSISTANT_CHAT: ai xem, xem của khách nào, bao nhiêu lượt.
// Số thẻ, PIN, OTP khách lỡ gõ đã bị che từ lúc lưu (redact trong routes/assistant.js) nên ở đây không lộ ra.
router.get('/assistant/customers/:id', can('assistant.view'), wrap(async (req, res) => {
    const id = intParam(req.params.id);
    const u = (await db.query('SELECT id, full_name, phone FROM users WHERE id = $1', [id])).rows[0];
    if (!u) throw notFound('Không tìm thấy khách hàng');
    const before = intParam(req.query.before);
    const r = await db.query(`SELECT * FROM assistant_logs WHERE user_id = $1 ${before ? 'AND id < $2' : ''} ORDER BY id DESC LIMIT 51`,
        before ? [id, before] : [id]);
    const rows = r.rows.slice(0, 50);
    const sum = (await db.query(`SELECT COUNT(*)::int AS questions, COUNT(*) FILTER (WHERE helpful = false)::int AS unhelpful,
        COUNT(*) FILTER (WHERE source = 'rules')::int AS by_rules FROM assistant_logs WHERE user_id = $1`, [id])).rows[0];
    await log(req, 'VIEW_ASSISTANT_CHAT', 'user:' + id, `Xem ${rows.length} lượt hỏi đáp của ${u.full_name} với Trợ lý AI`);
    res.json({
        customer: { id: u.id, fullName: u.full_name, phone: maskPhone(u.phone) },
        retentionDays: assistant.RETENTION_DAYS,
        summary: { questions: sum.questions, unhelpful: sum.unhelpful, byRules: sum.by_rules },
        items: rows.map((l) => ({ id: l.id, question: l.question, answer: l.answer, source: l.source, actions: l.actions, ms: l.ms,
            helpful: l.helpful, createdAt: l.created_at })),
        hasMore: r.rows.length > 50
    });
}));

module.exports = { router };
