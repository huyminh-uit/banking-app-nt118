/**
 * Chuyển tiền (POST /transfers) và tra tên người nhận (GET /accounts/lookup). Đây là luồng quan trọng nhất của hệ
 * thống, đọc kỹ phần comment trong POST / trước khi sửa.
 * Chuyển nội bộ: trừ người gửi và cộng người nhận trong cùng 1 transaction. Chuyển sang ngân hàng khác là mô phỏng:
 * tên chủ tài khoản tra trong bảng external_accounts (dữ liệu mẫu), tiền chỉ trừ ở phía người gửi và ghi kênh
 * napas247, không có kết nối NAPAS thật.
 */
const express = require('express');
const crypto = require('crypto');
const db = require('../db');
const v = require('../utils/validate');
const pin = require('../services/pin');
const face = require('./face');
const ledger = require('../services/ledger');
const notify = require('../services/notify');
const categories = require('../utils/categories');
const { money, startOfTodayVN, txCode, upperNoAccent } = require('../utils/format');
const { bad, forbidden, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');
const limits = require('../services/limits');
const { PER_TRANSACTION, FACE_THRESHOLD } = require('./me');

const INTERNAL = 'BAPP';
const MIN_AMOUNT = 10000;

const router = express.Router();
router.use(requireAuth);

/** Tài khoản thanh toán của người dùng (mỗi người đúng 1 tài khoản). */
async function myAccount(client, userId) {
    return (await client.query('SELECT * FROM accounts WHERE user_id = $1', [userId])).rows[0];
}

/** Tra tên chủ tài khoản: nội bộ tìm trong bảng accounts, ngân hàng khác tìm qua bảng external_accounts. */
async function findReceiver(bankCode, accountNo) {
    if (bankCode === INTERNAL) {
        const r = await db.query(
            `SELECT a.id, a.account_no, a.user_id, a.status, u.full_name FROM accounts a
             JOIN users u ON u.id = a.user_id WHERE a.account_no = $1`, [accountNo]);
        const a = r.rows[0];
        if (!a || a.status !== 'active') return null;
        return { internal: true, accountId: a.id, userId: a.user_id, name: a.full_name, accountNo: a.account_no };
    }
    const r = await db.query(
        'SELECT holder_name FROM external_accounts WHERE bank_code = $1 AND account_no = $2', [bankCode, accountNo]);
    if (!r.rows.length) return null;
    return { internal: false, name: r.rows[0].holder_name, accountNo };
}

// GET /accounts/lookup?bankCode=BAPP&accountNo=1122334455
const lookupRouter = express.Router();
lookupRouter.use(requireAuth);
// Trả tên chủ tài khoản để app hiện cho người dùng soát trước khi chuyển. isOwn = true nếu là tài khoản của chính
// mình (app chặn chuyển cho bản thân)
lookupRouter.get('/lookup', wrap(async (req, res) => {
    const bankCode = v.str(req.query.bankCode).toUpperCase() || INTERNAL;
    const accountNo = v.digits(req.query.accountNo);
    if (accountNo.length < 6 || accountNo.length > 19) throw bad('INVALID_ACCOUNT', 'Số tài khoản không hợp lệ');
    const bank = await db.query('SELECT short_name FROM banks WHERE code = $1', [bankCode]);
    if (!bank.rows.length) throw bad('INVALID_BANK', 'Ngân hàng không hợp lệ');

    const receiver = await findReceiver(bankCode, accountNo);
    if (!receiver) throw notFound(`Không tìm thấy tài khoản tại ${bank.rows[0].short_name}`);
    res.json({
        bankCode, accountNo, name: receiver.name,
        isOwn: receiver.internal && receiver.userId === req.user.id
    });
}));

/**
 * POST /transfers — chuyển tiền.
 * body: bankCode, accountNo, amount, note, pinToken, faceToken (bắt buộc khi > 10 triệu), idempotencyKey.
 * Thứ tự xử lý, mỗi bước đều có lý do:
 * 1. Chống gửi trùng: cùng idempotencyKey thì trả lại giao dịch cũ, không làm gì thêm. Kiểm tra TRƯỚC cả PIN vì khi
 * app gửi lại do rớt mạng thì pinToken của lần đầu đã bị tiêu rồi.
 * 2. Kiểm tra dữ liệu: số tiền, ngân hàng, người nhận tồn tại, không phải chính mình.
 * 3. Tiêu faceToken (nếu trên 10 triệu) rồi mới tiêu pinToken.
 * 4. Trong 1 transaction: khoá tài khoản → kiểm tra trạng thái, số dư, hạn mức ngày → ghi sổ dòng tiền ra (và dòng
 * tiền vào nếu người nhận ở trong hệ thống) → tạo thông báo cho cả 2 bên. Lỗi ở bất kỳ đâu là ROLLBACK hết, không có
 * chuyện trừ bên này mà chưa cộng bên kia.
 * 5. Hai request cùng idempotencyKey tới gần như cùng lúc: cả 2 đều qua được bước 1, nhưng cột idempotency_key có
 * ràng buộc UNIQUE nên request ghi sau bị PostgreSQL từ chối (mã 23505) và được trả về giao dịch của request trước.
 */
router.post('/', wrap(async (req, res) => {
    const u = req.user;
    const bankCode = v.str(req.body.bankCode).toUpperCase() || INTERNAL;
    const accountNo = v.digits(req.body.accountNo);
    const amount = v.amount(req.body.amount);
    const note = v.note(req.body.note) || `${upperNoAccent(u.full_name)} chuyen tien`;
    const idem = v.str(req.body.idempotencyKey).slice(0, 64) || null;

    // Gửi lại cùng idempotencyKey (mạng chập chờn, bấm 2 lần) thì trả lại giao dịch cũ, không trừ tiền lần nữa
    if (idem) {
        const old = await db.query(
            `SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.account_id
             WHERE a.user_id = $1 AND t.idempotency_key = $2`, [u.id, idem]);
        if (old.rows.length) {
            const acc = await myAccount(db, u.id);
            return res.json({ transaction: ledger.toJson(old.rows[0]), balance: acc.balance, duplicated: true });
        }
    }

    if (amount < MIN_AMOUNT) throw bad('AMOUNT_TOO_SMALL', `Số tiền tối thiểu ${money(MIN_AMOUNT)} VND`);
    if (amount > PER_TRANSACTION) {
        throw bad('E62', `Mỗi giao dịch tối đa ${money(PER_TRANSACTION)} VND`);
    }

    const bank = (await db.query('SELECT * FROM banks WHERE code = $1', [bankCode])).rows[0];
    if (!bank) throw bad('INVALID_BANK', 'Ngân hàng không hợp lệ');
    const receiver = await findReceiver(bankCode, accountNo);
    if (!receiver) throw notFound(`Không tìm thấy tài khoản tại ${bank.short_name}`);
    if (receiver.internal && receiver.userId === u.id) throw bad('SAME_ACCOUNT', 'Không thể chuyển tiền cho chính tài khoản này');

    // Trên 10 triệu: phải có faceToken do server cấp sau khi so khớp khuôn mặt với ảnh eKYC (không tin cờ từ app).
    // Kiểm tra khuôn mặt trước PIN để thiếu faceToken thì app quét mặt xong gửi lại, mã PIN chưa bị dùng mất.
    const faceVerified = amount > FACE_THRESHOLD;
    if (faceVerified) face.consume(u, req.body.faceToken);
    pin.consume(u, req.body.pinToken);

    const run = () => db.tx(async (c) => {
        const mine = await myAccount(c, u.id);
        // Khoá theo thứ tự id tăng dần để 2 người chuyển chéo cho nhau cùng lúc không bị deadlock
        const ids = receiver.internal ? [mine.id, receiver.accountId].sort((a, b) => a - b) : [mine.id];
        const locked = {};
        for (const id of ids) locked[id] = await ledger.lock(c, id);
        const from = locked[mine.id];

        if (from.status !== 'active') throw forbidden('ACCOUNT_LOCKED', 'Tài khoản đang bị khoá');
        if (from.balance < amount) {
            throw bad('INSUFFICIENT_BALANCE', `Số dư không đủ (khả dụng ${money(from.balance)} VND)`, { balance: from.balance });
        }
        await limits.check(c, u, from.id, amount);

        const ref = crypto.randomUUID();
        const code = txCode();
        const outTx = await ledger.post(c, from, {
            code, direction: 'out', amount, type: 'transfer',
            channel: receiver.internal ? 'internal' : 'napas247',
            counterpartyName: receiver.name, counterpartyAccount: receiver.accountNo, counterpartyBank: bankCode,
            note, category: categories.forTransfer(note, 'out'), faceVerified, transferRef: ref, idempotencyKey: idem
        });
        await notify.balanceChange(c, u.id, outTx);

        if (receiver.internal) {
            const to = locked[receiver.accountId];
            const inTx = await ledger.post(c, to, {
                code, direction: 'in', amount, type: 'transfer', channel: 'internal',
                counterpartyName: u.full_name, counterpartyAccount: from.account_no, counterpartyBank: INTERNAL,
                note, category: categories.forTransfer(note, 'in'), transferRef: ref
            });
            await notify.balanceChange(c, receiver.userId, inTx);
        }
        return { tx: outTx, balance: from.balance };
    });

    let result;
    try {
        result = await run();
    } catch (e) {
        // 2 request cùng idempotencyKey đến gần như cùng lúc: request sau trả về giao dịch của request trước
        if (e.code === '23505' && idem) {
            const old = await db.query(
                `SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.account_id
                 WHERE a.user_id = $1 AND t.idempotency_key = $2`, [u.id, idem]);
            const acc = await myAccount(db, u.id);
            return res.json({ transaction: ledger.toJson(old.rows[0]), balance: acc.balance, duplicated: true });
        }
        throw e;
    }

    res.status(201).json({ transaction: ledger.toJson(result.tx), balance: result.balance });
}));

module.exports = { router, lookupRouter, myAccount, INTERNAL };
