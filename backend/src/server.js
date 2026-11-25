const config = require('./config');
const app = require('./app');
const { pool } = require('./db');
const push = require('./services/push');
const loans = require('./routes/loans');
const face = require('./services/face');
const alerts = require('./admin/alerts');

const server = app.listen(config.port, process.env.HOST || '127.0.0.1', () => {
    console.log(`Banking App API chạy ở cổng ${config.port} (${config.env})`);
});

// Việc chạy nền: gửi thông báo đẩy mỗi 3 giây, quét giao dịch đáng ngờ mỗi 20 giây, tự trích nợ + nhắc nợ mỗi giờ
const timers = [];
if (process.env.NODE_ENV !== 'test') {
    timers.push(setInterval(() => push.flush(), 3000));
    const debit = () => loans.autoDebitDue().then((n) => n && console.log(`Đã tự trích nợ ${n} kỳ vay đến hạn`)).catch((e) => console.error(e.message));
    timers.push(setTimeout(debit, 30000), setInterval(debit, 60 * 60 * 1000));
    const remind = () => loans.remindDue().then((n) => n && console.log(`Đã gửi ${n} thông báo nhắc nợ`)).catch((e) => console.error(e.message));
    timers.push(setTimeout(remind, 45000), setInterval(remind, 60 * 60 * 1000));
    timers.push(setInterval(() => alerts.scan().catch((e) => console.error('Quét cảnh báo lỗi:', e.message)), 20000));
    // Nạp sẵn model nhận diện khuôn mặt để lần xác thực đầu không phải chờ
    face.init().then(() => console.log('Đã nạp model nhận diện khuôn mặt')).catch((e) => console.error('Không nạp được model khuôn mặt:', e.message));
}

// pm2 restart / deploy: đóng kết nối gọn gàng
function shutdown() {
    timers.forEach((t) => clearInterval(t));
    server.close(() => pool.end().then(() => process.exit(0)));
    setTimeout(() => process.exit(1), 10000).unref();
}
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);
