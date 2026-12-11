/**
 * Giấy tờ khách tải lên kèm hồ sơ vay / hồ sơ thẻ tín dụng (sao kê lương, hợp đồng lao động, giấy đăng ký kinh doanh...).
 * App tải từng file lên trước, nhận lại mã giấy tờ rồi gửi kèm khi nộp hồ sơ. File chỉ nhân viên thẩm định xem được.
 */
const express = require('express');
const fs = require('fs');
const multer = require('multer');
const db = require('../db');
const uploads = require('../services/uploads');
const { bad, notFound } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

const KINDS = {
    salary: 'Sao kê lương',
    contract: 'Hợp đồng lao động',
    business_license: 'Giấy đăng ký hộ kinh doanh',
    lease: 'Hợp đồng thuê mặt bằng',
    other: 'Giấy tờ khác'
};
const MAX_SIZE = 5 * 1024 * 1024;
const MAX_PENDING = 10;   // số file chưa gắn hồ sơ tối đa của 1 khách (chống tải lên tràn lan)

const upload = multer({ storage: multer.memoryStorage(), limits: { fileSize: MAX_SIZE, files: 1 } });

/** Nhận diện loại file theo nội dung thật (không tin đuôi file hay Content-Type do máy khách gửi). */
function sniff(buf) {
    if (uploads.isJpeg(buf)) return { ext: 'jpg', mime: 'image/jpeg' };
    if (uploads.isImage(buf)) return { ext: 'png', mime: 'image/png' };
    if (buf && buf.length > 5 && buf.slice(0, 5).toString('latin1') === '%PDF-') return { ext: 'pdf', mime: 'application/pdf' };
    return null;
}

/** Giấy tờ trả cho app / web nội bộ (không kèm đường dẫn file trên server). */
const json = (d) => ({ id: d.id, kind: d.kind, kindName: KINDS[d.kind] || d.kind, name: d.original_name, mime: d.mime, size: d.size, createdAt: d.created_at });

// POST /documents — multipart: file + kind. Tải 1 file lên trước khi nộp hồ sơ. Loại file xác định bằng mấy byte đầu
// của nội dung (sniff). File lưu ngoài thư mục web, CSDL chỉ giữ đường dẫn. Trả về mã giấy tờ để app gửi kèm lúc nộp
// hồ sơ
router.post('/', upload.single('file'), wrap(async (req, res) => {
    const kind = KINDS[req.body.kind] ? req.body.kind : null;
    if (!kind) throw bad('INVALID_KIND', 'Loại giấy tờ không hợp lệ');
    if (!req.file) throw bad('MISSING_FILE', 'Chưa chọn file');
    const type = sniff(req.file.buffer);
    if (!type) throw bad('INVALID_FILE', 'Chỉ nhận file PDF, JPG hoặc PNG');
    const pending = await db.query('SELECT COUNT(*)::int AS n FROM documents WHERE user_id = $1 AND loan_id IS NULL AND credit_app_id IS NULL', [req.user.id]);
    if (pending.rows[0].n >= MAX_PENDING) throw bad('TOO_MANY_FILES', 'Bạn đã tải lên quá nhiều file chưa dùng, hãy xoá bớt rồi thử lại');
    // multer đọc tên file theo latin1, chuyển lại UTF-8 để giữ tên tiếng Việt
    const name = Buffer.from(req.file.originalname || 'tai-lieu', 'latin1').toString('utf8').replace(/[\\/\x00-\x1f]/g, '_').slice(-150);
    const path = uploads.save('documents', req.file.buffer, type.ext);
    const r = await db.query(
        `INSERT INTO documents (user_id, kind, original_name, mime, size, file_path) VALUES ($1,$2,$3,$4,$5,$6) RETURNING *`,
        [req.user.id, kind, name, type.mime, req.file.size, path]);
    res.status(201).json(json(r.rows[0]));
}));

// DELETE /documents/:id — chỉ xoá được file chưa nộp kèm hồ sơ nào
router.delete('/:id', wrap(async (req, res) => {
    const r = await db.query(
        `DELETE FROM documents WHERE id = $1 AND user_id = $2 AND loan_id IS NULL AND credit_app_id IS NULL RETURNING file_path`,
        [parseInt(req.params.id, 10) || 0, req.user.id]);
    if (!r.rows.length) throw notFound('Không tìm thấy file hoặc file đã nộp kèm hồ sơ');
    fs.unlink(uploads.resolve(r.rows[0].file_path), () => {});
    res.json({ ok: true });
}));

/**
 * Gắn các giấy tờ đã tải lên vào 1 hồ sơ (gọi trong transaction). Kiểm tra file là của đúng khách, chưa dùng cho hồ sơ khác
 * và có đủ loại bắt buộc.
 */
async function attach(c, userId, ids, { loanId = null, creditAppId = null, required = [] }) {
    const list = [...new Set((Array.isArray(ids) ? ids : []).map((x) => parseInt(x, 10)).filter((x) => x > 0))].slice(0, 8);
    const rows = list.length
        ? (await c.query('SELECT * FROM documents WHERE id = ANY($1) AND user_id = $2 AND loan_id IS NULL AND credit_app_id IS NULL FOR UPDATE', [list, userId])).rows
        : [];
    if (rows.length !== list.length) throw bad('INVALID_DOCUMENT', 'Có giấy tờ không hợp lệ hoặc đã dùng cho hồ sơ khác, vui lòng tải lại');
    for (const kind of required) {
        if (!rows.some((d) => d.kind === kind)) throw bad('DOCUMENT_REQUIRED', `Hồ sơ thiếu ${KINDS[kind].toLowerCase()}, vui lòng tải lên`, { kind });
    }
    if (rows.length) await c.query('UPDATE documents SET loan_id = $2, credit_app_id = $3 WHERE id = ANY($1)', [list, loanId, creditAppId]);
    return rows.length;
}

/** Danh sách giấy tờ của 1 hồ sơ (cho nhân viên thẩm định). */
async function listFor({ loanId = null, creditAppId = null }) {
    const r = loanId
        ? await db.query('SELECT * FROM documents WHERE loan_id = $1 ORDER BY id', [loanId])
        : await db.query('SELECT * FROM documents WHERE credit_app_id = $1 ORDER BY id', [creditAppId]);
    return r.rows.map(json);
}

module.exports = { router, attach, listFor, json, KINDS };
