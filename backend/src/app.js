/**
 * Lắp ráp ứng dụng Express: các lớp bảo vệ chung, rồi gắn từng nhóm API vào đường dẫn của nó, rồi phục vụ web nội bộ,
 * cuối cùng là xử lý lỗi. File này chỉ "nối dây", không chứa nghiệp vụ. Việc mở cổng và chạy nền nằm ở server.js
 * (tách ra để bộ kiểm thử nạp app mà không mở cổng).
 * Muốn biết 1 API nằm ở file nào thì tra bảng app.use bên dưới: /api/v1/cards → routes/cards.js...
 * Thứ tự app.use có ý nghĩa: Express thử từ trên xuống, nên /me/ekyc và /me/devices phải đứng TRƯỚC /me, và 2 dòng xử
 * lý lỗi phải nằm cuối cùng.
 */
const express = require('express');
const helmet = require('helmet');
const cors = require('cors');
const morgan = require('morgan');
const db = require('./db');
const mailer = require('./utils/mailer');
const { notFound, handler } = require('./middleware/error');

const app = express();
app.set('trust proxy', 1);   // chạy sau nginx, lấy đúng IP người dùng
app.disable('x-powered-by');
app.use(helmet({
    contentSecurityPolicy: {
        directives: { 'img-src': ["'self'", 'data:', 'blob:'] } // web admin hiển thị ảnh eKYC tải về dạng blob
    }
}));
app.use(cors());
// Body JSON tối đa 100kb. Ảnh và file không đi đường này mà đi multipart (multer) ở từng route
app.use(express.json({ limit: '100kb' }));
app.use(morgan(':date[iso] :method :url :status :response-time ms'));

// GET /health — kiểm tra nhanh server còn sống không: thử 1 câu SQL, báo đang gửi mail thật hay chỉ in log, có bật
// thông báo đẩy không. Script deploy và bộ kiểm thử gọi cái này đầu tiên
app.get('/api/v1/health', async (req, res) => {
    let database = 'ok';
    try {
        await db.query('SELECT 1');
    } catch (e) {
        database = 'error';
    }
    res.status(database === 'ok' ? 200 : 503).json({
        status: database === 'ok' ? 'ok' : 'degraded', database, mail: mailer.isReady() ? 'smtp' : 'log', push: push.isReady() ? 'fcm' : 'off',
        time: new Date().toISOString()
    });
});

const path = require('path');
const fs = require('fs');
const push = require('./services/push');
const face = require('./routes/face');
const transfers = require('./routes/transfers');
app.use('/api/v1/auth', require('./routes/auth').router);
app.use('/api/v1/auth', face.loginRouter);
app.use('/api/v1/me/ekyc', require('./routes/ekyc').router);
app.use('/api/v1/me/devices', require('./routes/devices').router);
app.use('/api/v1/me', require('./routes/me').router);
app.use('/api/v1/face', face.router);
app.use('/api/v1/cards', require('./routes/cards').router);
app.use('/api/v1/loans', require('./routes/loans').router);
app.use('/api/v1/wallets', require('./routes/wallets').router);
app.use('/api/v1/chat', require('./routes/chat').router);
app.use('/api/v1/cases', require('./routes/cases').router);
app.use('/api/v1/documents', require('./routes/documents').router);
app.use('/api/v1/promotions', require('./routes/promotions').router);
app.use('/api/v1/assistant', require('./routes/assistant').router);
app.use('/api/v1/admin', require('./routes/admin').router);
app.use('/api/v1/home', require('./routes/home').router);
app.use('/api/v1/accounts', transfers.lookupRouter);
app.use('/api/v1/transfers', transfers.router);
app.use('/api/v1/transactions', require('./routes/transactions').router);
app.use('/api/v1/recipients', require('./routes/recipients').router);
app.use('/api/v1/banks', require('./routes/banks').router);
app.use('/api/v1/notifications', require('./routes/notifications').router);
app.use('/api/v1/payments', require('./routes/payments').router);
app.use('/api/v1/savings', require('./routes/savings').router);
app.use('/api/v1/insights', require('./routes/insights').router);

// Web admin (React, đã build sẵn vào admin-web/dist): /admin
// Bình thường admin-web nằm cạnh thư mục backend (đúng như trên GitHub). Bản nộp đồ án thì tách 2 thư mục
// Source_Code/Back-end/backend và Source_Code/Front-end/admin-web, nên tìm thêm ở vị trí đó để chạy được ngay mà
// không phải chép thư mục
const adminDist = ['../../admin-web/dist', '../../../Front-end/admin-web/dist']
    .map((p) => path.join(__dirname, p)).find((p) => fs.existsSync(path.join(p, 'index.html')));
if (adminDist) {
    app.use('/admin', express.static(adminDist, { index: false, maxAge: '1h' }));
    // Web nội bộ là ứng dụng 1 trang: mọi đường dẫn /admin/... không trùng file tĩnh đều trả index.html, phần còn lại
    // do React tự điều hướng
    app.get(/^\/admin(\/.*)?$/, (req, res) => res.sendFile(path.join(adminDist, 'index.html')));
}

app.use(notFound);
app.use(handler);

module.exports = app;
