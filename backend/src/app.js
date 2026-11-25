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
app.use(express.json({ limit: '100kb' }));
app.use(morgan(':date[iso] :method :url :status :response-time ms'));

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
const adminDist = path.join(__dirname, '../../admin-web/dist');
if (fs.existsSync(adminDist)) {
    app.use('/admin', express.static(adminDist, { index: false, maxAge: '1h' }));
    app.get(/^\/admin(\/.*)?$/, (req, res) => res.sendFile(path.join(adminDist, 'index.html')));
}

app.use(notFound);
app.use(handler);

module.exports = app;
