/**
 * API /me/ekyc: khách gửi hồ sơ xác thực CCCD (thông tin + ảnh 2 mặt thẻ + ảnh chân dung) và xem trạng thái hồ sơ.
 * Server KHÔNG tự duyệt. Hồ sơ vào trạng thái pending, nhân viên xem ảnh trên web nội bộ rồi duyệt hoặc từ chối
 * (admin/ekyc.js). Duyệt xong tài khoản mới được nâng hạn mức, mở thẻ quốc tế, vay, và có khuôn mặt mẫu để xác thực
 * giao dịch lớn.
 */
const express = require('express');
const db = require('../db');
const v = require('../utils/validate');
const notify = require('../services/notify');
const face = require('../services/face');
const uploads = require('../services/uploads');
const { upperVi } = require('../utils/format');
const { bad, conflict } = require('../utils/errors');
const { requireAuth } = require('../middleware/auth');
const { wrap } = require('../middleware/error');

const router = express.Router();
router.use(requireAuth);

/** '15/04/2004' → '2004-04-15' (dạng CSDL lưu), sai định dạng trả null. */
function parseDate(s) {
    const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(v.str(s));
    return m ? `${m[3]}-${m[2]}-${m[1]}` : null;
}

/** Hồ sơ eKYC trả cho app: trạng thái, lý do từ chối (nếu có), giờ gửi, giờ duyệt. */
function requestJson(r) {
    if (!r) return null;
    return { id: r.id, status: r.status, reason: r.reason, createdAt: r.created_at, reviewedAt: r.reviewed_at };
}

// GET /me/ekyc — trạng thái xác thực CCCD
router.get('/', wrap(async (req, res) => {
    const r = await db.query('SELECT * FROM ekyc_requests WHERE user_id = $1 ORDER BY id DESC LIMIT 1', [req.user.id]);
    res.json({ ekycStatus: req.user.ekyc_status, request: requestJson(r.rows[0]) });
}));

/**
 * POST /me/ekyc — gửi hồ sơ (multipart/form-data):
 *   ảnh: front (mặt trước CCCD), back (mặt sau), selfie (ảnh chân dung)
 *   chữ: idNumber, fullName, dob (dd/MM/yyyy), gender, issuedDate, address
 * Hồ sơ chuyển sang "Chờ duyệt", nhân viên kiểm tra ảnh trên web admin rồi duyệt / từ chối.
 */
router.post('/', uploads.images.fields([{ name: 'front', maxCount: 1 }, { name: 'back', maxCount: 1 }, { name: 'selfie', maxCount: 1 }]),
    wrap(async (req, res) => {
        const u = req.user;
        if (u.ekyc_status === 'verified') throw bad('EKYC_DONE', 'Tài khoản đã xác thực CCCD');
        if (u.ekyc_status === 'pending') throw conflict('EKYC_PENDING', 'Hồ sơ của bạn đang chờ duyệt');
        const f = req.files || {};
        const front = f.front && f.front[0], back = f.back && f.back[0], selfie = f.selfie && f.selfie[0];
        if (!front || !back || !selfie) throw bad('MISSING_IMAGES', 'Cần đủ ảnh mặt trước, mặt sau CCCD và ảnh chân dung');
        for (const x of [front, back, selfie]) {
            if (!uploads.isImage(x.buffer)) throw bad('INVALID_IMAGE', 'Ảnh không hợp lệ');
        }

        const idNumber = v.digits(req.body.idNumber);
        if (!/^\d{12}$/.test(idNumber)) throw bad('INVALID_ID', 'Số CCCD gồm 12 chữ số');
        const name = upperVi(v.fullName(req.body.fullName));
        // Họ tên trên CCCD phải trùng tên đã đăng ký tài khoản. Chặn luôn việc dùng CCCD của người khác để xác thực
        if (name !== u.full_name) throw bad('NAME_MISMATCH', 'Họ tên trên CCCD không khớp với tên đăng ký tài khoản');
        const dob = parseDate(req.body.dob);
        if (!dob) throw bad('INVALID_DOB', 'Ngày sinh không hợp lệ (dd/MM/yyyy)');
        const age = (Date.now() - new Date(dob).getTime()) / (365.25 * 86400000);
        if (age < 15) throw bad('TOO_YOUNG', 'Chủ tài khoản phải từ 15 tuổi trở lên');
        const dup = await db.query(`SELECT 1 FROM users WHERE id_number = $1 AND id <> $2
            UNION ALL SELECT 1 FROM ekyc_requests WHERE id_number = $1 AND user_id <> $2 AND status = 'pending'`, [idNumber, u.id]);
        if (dup.rows.length) throw conflict('ID_EXISTS', 'Số CCCD này đã được dùng cho tài khoản khác');

        // Máy tự kiểm tra ảnh chân dung có khuôn mặt rõ không (để nhân viên tham khảo + làm mẫu so khớp sau này)
        let descriptor = null, faceCheck = 'skipped';
        if (uploads.isJpeg(selfie.buffer)) {
            try {
                descriptor = await face.descriptor(selfie.buffer);
                faceCheck = descriptor ? 'ok' : 'no_face';
            } catch (e) {
                console.error('Lỗi nhận diện khuôn mặt:', e.message);
            }
        }
        if (faceCheck === 'no_face') throw bad('NO_FACE', 'Không thấy rõ khuôn mặt trong ảnh chân dung, vui lòng chụp lại');

        // Ảnh lưu ra đĩa trước, CSDL chỉ lưu đường dẫn. Vector khuôn mặt của ảnh chân dung (128 số) lưu kèm hồ sơ;
        // khi nhân viên duyệt, vector này được chép sang users.face_descriptor làm mẫu so khớp
        const folder = `ekyc/${u.id}`;
        const paths = [uploads.save(folder, front.buffer), uploads.save(folder, back.buffer), uploads.save(folder, selfie.buffer)];
        const r = await db.tx(async (c) => {
            const row = await c.query(
                `INSERT INTO ekyc_requests (user_id, id_number, full_name, dob, gender, id_issued, address,
                    front_path, back_path, selfie_path, face_descriptor, face_check)
                 VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12) RETURNING *`,
                [u.id, idNumber, name, dob, v.str(req.body.gender).slice(0, 10) || null, parseDate(req.body.issuedDate),
                    v.str(req.body.address).slice(0, 200) || null, paths[0], paths[1], paths[2], descriptor, faceCheck]);
            await c.query(`UPDATE users SET ekyc_status = 'pending', updated_at = now() WHERE id = $1`, [u.id]);
            await notify.add(c, u.id, { type: 'system', icon: 'shield', title: 'Đã nhận hồ sơ xác thực CCCD',
                body: 'Hồ sơ đang được kiểm tra, thường hoàn tất trong vòng 30 phút (giờ hành chính).' });
            return row.rows[0];
        });
        res.status(201).json({ ekycStatus: 'pending', request: requestJson(r) });
    }));

module.exports = { router };
