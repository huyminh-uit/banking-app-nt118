-- Cơ sở dữ liệu Banking App (PostgreSQL)
-- Tiền lưu bằng BIGINT, đơn vị VND (không có số lẻ).

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    full_name       VARCHAR(100) NOT NULL,
    phone           VARCHAR(10)  NOT NULL UNIQUE,
    email           VARCHAR(120) NOT NULL UNIQUE,
    password_hash   VARCHAR(100) NOT NULL,
    password_history TEXT[]      NOT NULL DEFAULT '{}',   -- 2 mật khẩu trước đó (đã băm)
    pin_hash        VARCHAR(100),
    pin_failed      INT          NOT NULL DEFAULT 0,
    pin_locked_until TIMESTAMPTZ,
    login_failed    INT          NOT NULL DEFAULT 0,
    login_locked_until TIMESTAMPTZ,
    dob             DATE,
    gender          VARCHAR(10),
    id_number       VARCHAR(12),
    id_issued       DATE,
    address         VARCHAR(200),
    ekyc_status     VARCHAR(10)  NOT NULL DEFAULT 'none',  -- none | pending | verified
    daily_limit     BIGINT       NOT NULL DEFAULT 200000000,
    status          VARCHAR(10)  NOT NULL DEFAULT 'active', -- active | locked
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Mỗi người 1 tài khoản thanh toán
CREATE TABLE IF NOT EXISTS accounts (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    account_no  VARCHAR(19) NOT NULL UNIQUE,
    balance     BIGINT      NOT NULL DEFAULT 0 CHECK (balance >= 0),
    status      VARCHAR(10) NOT NULL DEFAULT 'active',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_accounts_user ON accounts(user_id);

-- Sổ cái: mỗi lần tiền vào/ra là 1 dòng. Chuyển nội bộ tạo 2 dòng chung transfer_ref.
CREATE TABLE IF NOT EXISTS transactions (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(20)  NOT NULL,                 -- mã giao dịch hiển thị cho khách (FT...)
    account_id      BIGINT       NOT NULL REFERENCES accounts(id),
    direction       VARCHAR(3)   NOT NULL CHECK (direction IN ('in', 'out')),
    amount          BIGINT       NOT NULL CHECK (amount > 0),
    fee             BIGINT       NOT NULL DEFAULT 0,
    balance_after   BIGINT       NOT NULL,
    type            VARCHAR(12)  NOT NULL,                 -- transfer | bill | topup | savings | bonus
    channel         VARCHAR(20)  NOT NULL DEFAULT 'internal', -- internal | napas247 | system
    counterparty_name    VARCHAR(100),
    counterparty_account VARCHAR(19),
    counterparty_bank    VARCHAR(10),
    note            VARCHAR(140) NOT NULL DEFAULT '',
    category        VARCHAR(30)  NOT NULL DEFAULT 'Khác',
    category_by_user BOOLEAN     NOT NULL DEFAULT false,
    face_verified   BOOLEAN      NOT NULL DEFAULT false,
    status          VARCHAR(10)  NOT NULL DEFAULT 'success',
    transfer_ref    UUID,
    idempotency_key VARCHAR(64),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_tx_account_time ON transactions(account_id, created_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS idx_tx_idem ON transactions(account_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- Phiên đăng nhập (refresh token lưu dạng băm SHA-256)
CREATE TABLE IF NOT EXISTS sessions (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    refresh_hash  VARCHAR(64)  NOT NULL UNIQUE,
    device_name   VARCHAR(100) NOT NULL DEFAULT 'Không rõ',
    ip            VARCHAR(45),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at    TIMESTAMPTZ  NOT NULL,
    revoked_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id);

-- Mã OTP gửi qua email
CREATE TABLE IF NOT EXISTS otp_codes (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    purpose     VARCHAR(20)  NOT NULL,   -- register | reset_password | change_password | change_email | change_phone | confirm
    target      VARCHAR(120) NOT NULL,   -- email nhận mã
    user_id     BIGINT REFERENCES users(id) ON DELETE CASCADE,
    payload     JSONB        NOT NULL DEFAULT '{}',
    code_hash   VARCHAR(64)  NOT NULL,
    attempts    INT          NOT NULL DEFAULT 0,
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_otp_target ON otp_codes(target, created_at DESC);

-- Danh bạ người nhận
CREATE TABLE IF NOT EXISTS recipients (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name        VARCHAR(100) NOT NULL,
    account_no  VARCHAR(19)  NOT NULL,
    bank_code   VARCHAR(10)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (user_id, account_no, bank_code)
);

-- Ngân hàng nhận chuyển nhanh 24/7
CREATE TABLE IF NOT EXISTS banks (
    code        VARCHAR(10) PRIMARY KEY,
    short_name  VARCHAR(30)  NOT NULL,
    full_name   VARCHAR(120) NOT NULL,
    sort_order  INT          NOT NULL DEFAULT 0
);

-- Tài khoản ở ngân hàng khác (tra cứu tên người nhận qua cổng liên ngân hàng)
CREATE TABLE IF NOT EXISTS external_accounts (
    bank_code   VARCHAR(10)  NOT NULL REFERENCES banks(code),
    account_no  VARCHAR(19)  NOT NULL,
    holder_name VARCHAR(100) NOT NULL,
    PRIMARY KEY (bank_code, account_no)
);

CREATE TABLE IF NOT EXISTS notifications (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        VARCHAR(10)  NOT NULL,   -- tx | promo | system
    title       VARCHAR(100) NOT NULL,
    body        VARCHAR(300) NOT NULL,
    icon        VARCHAR(20)  NOT NULL DEFAULT 'info', -- in | out | bill | shield | gift | info
    tx_id       BIGINT REFERENCES transactions(id) ON DELETE SET NULL,
    read_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_notif_user ON notifications(user_id, created_at DESC);

-- Sổ tiết kiệm
CREATE TABLE IF NOT EXISTS savings (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(10)  NOT NULL UNIQUE,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    months      INT          NOT NULL,
    rate        NUMERIC(4,2) NOT NULL,
    amount      BIGINT       NOT NULL CHECK (amount > 0),
    monthly_interest BOOLEAN NOT NULL DEFAULT false,
    auto_renew  BOOLEAN      NOT NULL DEFAULT true,
    status      VARCHAR(10)  NOT NULL DEFAULT 'open',  -- open | closed
    opened_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    closed_at   TIMESTAMPTZ,
    payout      BIGINT
);
CREATE INDEX IF NOT EXISTS idx_savings_user ON savings(user_id);

-- Hoá đơn (điện, nước, internet, truyền hình) do nhà cung cấp đẩy sang
CREATE TABLE IF NOT EXISTS bills (
    id            BIGSERIAL PRIMARY KEY,
    service       VARCHAR(10)  NOT NULL,   -- electric | water | internet | tv
    provider      VARCHAR(50)  NOT NULL,
    customer_code VARCHAR(20)  NOT NULL,
    owner_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    holder_name   VARCHAR(100) NOT NULL,
    address       VARCHAR(200) NOT NULL,
    period        VARCHAR(20)  NOT NULL,   -- "Tháng 10/2026"
    usage_label   VARCHAR(30)  NOT NULL,
    usage         VARCHAR(30)  NOT NULL,
    due_date      DATE         NOT NULL,
    amount        BIGINT       NOT NULL CHECK (amount > 0),
    paid_tx_id    BIGINT REFERENCES transactions(id),
    paid_at       TIMESTAMPTZ,
    UNIQUE (service, customer_code, period)
);
