/**
 * Điểm khởi động của backend (pm2 chạy file này): mở cổng và hẹn giờ các việc chạy nền.
 * Các việc chạy nền đều viết theo kiểu "quét rồi xử lý cái nào tới hạn", chạy lại bao nhiêu lần cũng không làm trùng
 * (mỗi hàm tự đánh dấu cái đã xử lý trong CSDL). Nhờ vậy server tắt vài tiếng rồi bật lại thì lần quét kế tiếp tự làm
 * bù.
 * Chỉ nghe ở 127.0.0.1: bên ngoài phải đi qua Nginx (HTTPS), không gọi thẳng cổng 3000 được.
 */
const config = require('./config');
const app = require('./app');
const { pool } = require('./db');
const push = require('./services/push');
const loans = require('./routes/loans');
const savings = require('./routes/savings');
const payments = require('./routes/payments');
const credit = require('./services/credit');
const face = require('./services/face');
const alerts = require('./admin/alerts');
const assistant = require('./routes/assistant');

// Nạp danh mục sản phẩm vay từ CSDL ngay khi khởi động (lỗi thì dùng 2 sản phẩm mặc định trong loanCalc.js)
require('./services/loanProducts').reload().catch((e) => console.error('Chưa nạp được danh mục sản phẩm vay: ' + e.message));

const server = app.listen(config.port, process.env.HOST || '127.0.0.1', () => {
    console.log(`Banking App API chạy ở cổng ${config.port} (${config.env})`);
});

// Việc chạy nền: gửi thông báo đẩy mỗi 3 giây, quét giao dịch đáng ngờ mỗi 20 giây, tự trích nợ + nhắc nợ mỗi giờ,
// tiết kiệm / hoá đơn tự động / sao kê thẻ tín dụng mỗi giờ
const timers = [];
if (process.env.NODE_ENV !== 'test') {
    timers.push(setInterval(() => push.flush(), 3000));
    const debit = () => loans.autoDebitDue().then((n) => n && console.log(`Đã tự trích nợ ${n} kỳ vay đến hạn`)).catch((e) => console.error(e.message));
    timers.push(setTimeout(debit, 30000), setInterval(debit, 60 * 60 * 1000));
    const remind = () => loans.remindDue().then((n) => n && console.log(`Đã gửi ${n} thông báo nhắc nợ`)).catch((e) => console.error(e.message));
    timers.push(setTimeout(remind, 45000), setInterval(remind, 60 * 60 * 1000));
    timers.push(setInterval(() => alerts.scan().catch((e) => console.error('Quét cảnh báo lỗi:', e.message)), 20000));
    // 5 việc chạy nối tiếp nhau, việc nào lỗi thì ghi log rồi làm việc kế, không để 1 lỗi chặn cả chuỗi. Chỉ in log
    // khi thực sự có xử lý gì
    const hourly = async () => {
        const jobs = [
            ['Tiết kiệm', () => savings.processDue()],
            ['Hoá đơn kỳ mới', () => payments.issueNewBills()],
            ['Tự động thanh toán hoá đơn', () => payments.runAutopay()],
            ['Thẻ tín dụng', () => credit.runCycle()],
            ['Xoá nhật ký trợ lý quá hạn', () => assistant.purgeOld()]
        ];
        for (const [name, run] of jobs) {
            try {
                const r = await run();
                const did = typeof r === 'number' ? r : Object.values(r).reduce((a, b) => a + b, 0);
                if (did) console.log(`${name}: ${JSON.stringify(r)}`);
            } catch (e) {
                console.error(`${name} lỗi:`, e.message);
            }
        }
    };
    timers.push(setTimeout(hourly, 60000), setInterval(hourly, 60 * 60 * 1000));
    // Nạp sẵn model nhận diện khuôn mặt để lần xác thực đầu không phải chờ
    face.init().then(() => console.log('Đã nạp model nhận diện khuôn mặt')).catch((e) => console.error('Không nạp được model khuôn mặt:', e.message));
}

/**
 * pm2 restart / deploy gửi SIGTERM: ngừng hẹn giờ, đợi các request đang dở trả lời xong rồi mới đóng kết nối CSDL.
 * Quá 10 giây chưa xong thì thoát luôn để pm2 khởi động bản mới.
 */
function shutdown() {
    timers.forEach((t) => clearInterval(t));
    server.close(() => pool.end().then(() => process.exit(0)));
    setTimeout(() => process.exit(1), 10000).unref();
}
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);
