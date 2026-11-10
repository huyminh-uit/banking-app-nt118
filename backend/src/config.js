require('dotenv').config();

function required(name) {
    const v = process.env[name];
    if (!v) {
        console.error(`Thiếu biến môi trường ${name} (xem file .env.example)`);
        process.exit(1);
    }
    return v;
}

module.exports = {
    env: process.env.NODE_ENV || 'development',
    port: parseInt(process.env.PORT || '3000', 10),
    databaseUrl: required('DATABASE_URL'),
    jwtSecret: required('JWT_SECRET'),
    accessTtl: process.env.ACCESS_TOKEN_TTL || '15m',
    refreshDays: parseInt(process.env.REFRESH_TOKEN_DAYS || '30', 10),
    smtp: {
        host: process.env.SMTP_HOST,
        port: parseInt(process.env.SMTP_PORT || '587', 10),
        user: process.env.SMTP_USER,
        pass: process.env.SMTP_PASS,
        from: process.env.MAIL_FROM || process.env.SMTP_USER
    },
    welcomeBonus: parseInt(process.env.WELCOME_BONUS || '10000000', 10)
};
