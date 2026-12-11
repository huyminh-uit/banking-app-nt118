/**
 * Lưu ảnh người dùng gửi lên (CCCD, chân dung) vào thư mục riêng trên server, KHÔNG công khai qua web.
 * Chỉ API của nhân viên (đã đăng nhập web admin) mới đọc được ảnh.
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const multer = require('multer');
const { bad } = require('../utils/errors');

const ROOT = path.resolve(process.env.UPLOAD_DIR || path.join(__dirname, '../../uploads'));

/** Nhận ảnh JPEG/PNG tối đa 6 MB mỗi ảnh, giữ trong bộ nhớ để kiểm tra trước khi lưu. */
const images = multer({
    storage: multer.memoryStorage(),
    limits: { fileSize: 6 * 1024 * 1024, files: 4 },
    fileFilter: (req, file, cb) => {
        if (!/^image\/(jpeg|jpg|png)$/.test(file.mimetype)) return cb(bad('INVALID_IMAGE', 'Ảnh phải là JPG hoặc PNG'));
        cb(null, true);
    }
});

/** File JPEG luôn bắt đầu bằng 2 byte FF D8. */
function isJpeg(buf) {
    return buf && buf.length > 3 && buf[0] === 0xff && buf[1] === 0xd8;
}

/**
 * JPEG hoặc PNG (PNG bắt đầu bằng 8 byte cố định 89 50 4E 47 0D 0A 1A 0A). Kiểm tra theo nội dung thật, vì đuôi file
 * và Content-Type là do máy khách tự khai.
 */
function isImage(buf) {
    return isJpeg(buf) || (buf && buf.length > 8 && buf.slice(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])));
}

/** Lưu file, trả về đường dẫn tương đối (lưu trong CSDL). */
function save(folder, buf, ext = 'jpg') {
    const dir = path.join(ROOT, folder);
    fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
    const name = `${Date.now()}-${crypto.randomBytes(6).toString('hex')}.${ext}`;
    fs.writeFileSync(path.join(dir, name), buf, { mode: 0o600 });
    return path.join(folder, name);
}

/** Đường dẫn tuyệt đối an toàn (chặn ../ thoát ra ngoài thư mục ảnh). */
function resolve(rel) {
    const p = path.resolve(ROOT, rel);
    if (!p.startsWith(ROOT + path.sep)) throw bad('INVALID_PATH', 'Đường dẫn không hợp lệ');
    return p;
}

module.exports = { images, save, resolve, isJpeg, isImage, ROOT };
