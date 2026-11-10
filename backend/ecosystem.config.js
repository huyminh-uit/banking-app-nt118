// Cấu hình pm2: giữ API luôn chạy, tự khởi động lại khi lỗi hoặc khi VM reboot
module.exports = {
    apps: [{
        name: 'banking-api',
        script: 'src/server.js',
        cwd: __dirname,
        instances: 1,
        exec_mode: 'fork',
        max_memory_restart: '300M',
        env: { NODE_ENV: 'production', TZ: 'Asia/Ho_Chi_Minh' },
        time: true
    }]
};
