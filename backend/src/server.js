const config = require('./config');
const app = require('./app');
const { pool } = require('./db');

const server = app.listen(config.port, process.env.HOST || '127.0.0.1', () => {
    console.log(`Banking App API chạy ở cổng ${config.port} (${config.env})`);
});

// pm2 restart / deploy: đóng kết nối gọn gàng
function shutdown() {
    server.close(() => pool.end().then(() => process.exit(0)));
    setTimeout(() => process.exit(1), 10000).unref();
}
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);
