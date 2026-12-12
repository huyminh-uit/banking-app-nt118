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

-- =====================================================================
-- Phần bổ sung cuối kỳ: thẻ, vay, ví, eKYC, khuôn mặt, chat, thông báo đẩy, nhân viên
-- (chạy lại nhiều lần không sao: IF NOT EXISTS / ADD COLUMN IF NOT EXISTS)
-- =====================================================================

ALTER TABLE users ADD COLUMN IF NOT EXISTS face_descriptor REAL[];          -- vector khuôn mặt mẫu (từ ảnh eKYC)
ALTER TABLE users ADD COLUMN IF NOT EXISTS lock_reason VARCHAR(200);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS pushed_at TIMESTAMPTZ;   -- đã gửi thông báo đẩy (FCM)
UPDATE notifications SET pushed_at = created_at WHERE pushed_at IS NULL AND created_at < now() - interval '1 minute';
CREATE INDEX IF NOT EXISTS idx_notif_push ON notifications(id) WHERE pushed_at IS NULL;

-- Mã BIN theo chuẩn VietQR/NAPAS để đọc mã QR của ngân hàng khác
ALTER TABLE banks ADD COLUMN IF NOT EXISTS bin VARCHAR(6);
UPDATE banks SET bin = CASE code
    WHEN 'BAPP' THEN '970499' WHEN 'VCB' THEN '970436' WHEN 'BIDV' THEN '970418' WHEN 'CTG' THEN '970415'
    WHEN 'TCB' THEN '970407' WHEN 'MB' THEN '970422' WHEN 'ACB' THEN '970416' WHEN 'VPB' THEN '970432'
    WHEN 'TPB' THEN '970423' ELSE bin END
WHERE bin IS NULL;

-- Thẻ ngân hàng
CREATE TABLE IF NOT EXISTS cards (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    account_id    BIGINT       NOT NULL REFERENCES accounts(id),
    product       VARCHAR(10)  NOT NULL,                 -- napas | visa | platinum
    number        VARCHAR(16)  NOT NULL UNIQUE,
    cvv           VARCHAR(3)   NOT NULL,
    expiry        VARCHAR(5)   NOT NULL,                 -- MM/YY
    physical      BOOLEAN      NOT NULL DEFAULT true,
    status        VARCHAR(10)  NOT NULL DEFAULT 'active', -- active | locked | lost | closed
    locked_by     VARCHAR(10),                           -- user | bank
    online_pay    BOOLEAN      NOT NULL DEFAULT true,
    atm           BOOLEAN      NOT NULL DEFAULT true,
    contactless   BOOLEAN      NOT NULL DEFAULT true,
    pin_hash      VARCHAR(100),
    credit_limit  BIGINT       NOT NULL DEFAULT 0,
    credit_used   BIGINT       NOT NULL DEFAULT 0 CHECK (credit_used >= 0),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_cards_user ON cards(user_id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_cards_one_per_product ON cards(user_id, product) WHERE status <> 'closed';

-- Hồ sơ mở thẻ tín dụng (nhân viên duyệt)
CREATE TABLE IF NOT EXISTS credit_applications (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(20)  NOT NULL UNIQUE,
    user_id         BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    income          BIGINT       NOT NULL,
    income_source   VARCHAR(60),
    job             VARCHAR(100),
    requested_limit BIGINT       NOT NULL,
    approved_limit  BIGINT,
    status          VARCHAR(10)  NOT NULL DEFAULT 'pending', -- pending | approved | rejected
    reason          VARCHAR(300),
    card_id         BIGINT REFERENCES cards(id),
    reviewed_by     BIGINT,
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_credit_app_user ON credit_applications(user_id, created_at DESC);

-- Khoản vay (hồ sơ → duyệt → giải ngân → trả nợ)
CREATE TABLE IF NOT EXISTS loans (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(20)  NOT NULL UNIQUE,
    user_id       BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    product       VARCHAR(10)  NOT NULL,                 -- consumer | business
    amount        BIGINT       NOT NULL CHECK (amount > 0),
    months        INT          NOT NULL CHECK (months > 0),
    rate          NUMERIC(4,2) NOT NULL,                 -- %/năm
    method        VARCHAR(10)  NOT NULL DEFAULT 'declining', -- declining (dư nợ giảm dần) | equal (trả đều)
    purpose       VARCHAR(200),
    income        BIGINT,
    income_source VARCHAR(60),
    collateral    VARCHAR(100),                          -- mã sổ tiết kiệm thế chấp (nếu có)
    business      JSONB,                                 -- thông tin hộ kinh doanh
    status        VARCHAR(10)  NOT NULL DEFAULT 'pending', -- pending | active | closed | rejected | cancelled
    reason        VARCHAR(300),
    first_due     DATE,
    paid_periods  INT          NOT NULL DEFAULT 0,
    paid_principal BIGINT      NOT NULL DEFAULT 0,
    paid_interest BIGINT       NOT NULL DEFAULT 0,
    auto_debit    BOOLEAN      NOT NULL DEFAULT true,
    reviewed_by   BIGINT,
    reviewed_at   TIMESTAMPTZ,
    disbursed_at  TIMESTAMPTZ,
    closed_at     TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_loans_user ON loans(user_id, created_at DESC);

-- Liên kết ví điện tử
CREATE TABLE IF NOT EXISTS wallet_links (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    wallet       VARCHAR(12)  NOT NULL,                  -- momo | zalopay | vnpay | shopeepay | cake | viettel
    wallet_phone VARCHAR(10)  NOT NULL,
    daily_limit  BIGINT       NOT NULL DEFAULT 5000000,
    enabled      BOOLEAN      NOT NULL DEFAULT true,
    status       VARCHAR(10)  NOT NULL DEFAULT 'linked', -- linked | unlinked
    linked_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    unlinked_at  TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_wallet_one_link ON wallet_links(user_id, wallet) WHERE status = 'linked';

-- Hồ sơ eKYC (ảnh CCCD + chân dung), nhân viên duyệt
CREATE TABLE IF NOT EXISTS ekyc_requests (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    id_number    VARCHAR(12)  NOT NULL,
    full_name    VARCHAR(100) NOT NULL,
    dob          DATE         NOT NULL,
    gender       VARCHAR(10),
    id_issued    DATE,
    address      VARCHAR(200),
    front_path   VARCHAR(200) NOT NULL,
    back_path    VARCHAR(200) NOT NULL,
    selfie_path  VARCHAR(200) NOT NULL,
    face_descriptor REAL[],
    face_check   VARCHAR(10),                            -- ok | no_face (máy tự kiểm tra ảnh chân dung)
    status       VARCHAR(10)  NOT NULL DEFAULT 'pending', -- pending | approved | rejected
    reason       VARCHAR(300),
    reviewed_by  BIGINT,
    reviewed_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ekyc_status ON ekyc_requests(status, created_at);

-- Chat với nhân viên hỗ trợ
CREATE TABLE IF NOT EXISTS chat_threads (
    user_id          BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    status           VARCHAR(10)  NOT NULL DEFAULT 'open',  -- open | closed
    staff_id         BIGINT,
    last_message_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    unread_staff     INT          NOT NULL DEFAULT 0,
    unread_user      INT          NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS chat_messages (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sender      VARCHAR(6)   NOT NULL,                    -- user | staff | system
    staff_id    BIGINT,
    staff_name  VARCHAR(60),
    body        VARCHAR(1000) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_chat_user ON chat_messages(user_id, id);
ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS image_path VARCHAR(200);   -- ảnh khách gửi (không công khai)

-- Thiết bị nhận thông báo đẩy (Firebase Cloud Messaging)
CREATE TABLE IF NOT EXISTS device_tokens (
    token       VARCHAR(300) PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    session_id  UUID,
    platform    VARCHAR(10)  NOT NULL DEFAULT 'android',
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_device_user ON device_tokens(user_id);

-- Nhân viên ngân hàng (đăng nhập web admin) và nhật ký thao tác
CREATE TABLE IF NOT EXISTS staff (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(30)  NOT NULL UNIQUE,
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(10)  NOT NULL DEFAULT 'staff',  -- admin | staff
    password_hash VARCHAR(100) NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT true,
    login_failed  INT          NOT NULL DEFAULT 0,
    locked_until  TIMESTAMPTZ,
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS audit_logs (
    id          BIGSERIAL PRIMARY KEY,
    staff_id    BIGINT REFERENCES staff(id),
    staff_name  VARCHAR(100),
    action      VARCHAR(40)  NOT NULL,
    target      VARCHAR(60),
    detail      VARCHAR(500),
    ip          VARCHAR(45),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_time ON audit_logs(created_at DESC);

-- =====================================================================
-- Hệ thống vận hành nội bộ (back-office): phân quyền, duyệt 2 lớp,
-- bảo mật đăng nhập nhân viên, tra soát, giám sát giao dịch, tham số
-- =====================================================================

-- Chức danh: admin | cskh | credit | card | supervisor | director | compliance
ALTER TABLE staff ALTER COLUMN role TYPE VARCHAR(12);
UPDATE staff SET role = 'cskh' WHERE role = 'staff';
ALTER TABLE staff ADD COLUMN IF NOT EXISTS email                VARCHAR(100);
ALTER TABLE staff ADD COLUMN IF NOT EXISTS totp_secret          VARCHAR(200);            -- đã mã hoá AES-256-GCM
ALTER TABLE staff ADD COLUMN IF NOT EXISTS totp_enabled         BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE staff ADD COLUMN IF NOT EXISTS totp_last_step       BIGINT  NOT NULL DEFAULT 0;  -- chống dùng lại mã
ALTER TABLE staff ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE staff ADD COLUMN IF NOT EXISTS password_changed_at  TIMESTAMPTZ;
ALTER TABLE staff ADD COLUMN IF NOT EXISTS password_history     TEXT[]  NOT NULL DEFAULT '{}';

-- Phiên làm việc của nhân viên (mỗi người 1 phiên, tự hết hạn khi không thao tác)
CREATE TABLE IF NOT EXISTS staff_sessions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    staff_id     BIGINT       NOT NULL REFERENCES staff(id),
    ip           VARCHAR(45),
    user_agent   VARCHAR(200),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ended_at     TIMESTAMPTZ,
    end_reason   VARCHAR(12)                          -- logout | idle | replaced | reset | disabled
);
CREATE INDEX IF NOT EXISTS idx_staff_sessions ON staff_sessions(staff_id) WHERE ended_at IS NULL;

-- Lịch sử đăng nhập (cả lần thành công lẫn thất bại)
CREATE TABLE IF NOT EXISTS staff_logins (
    id         BIGSERIAL PRIMARY KEY,
    staff_id   BIGINT,
    username   VARCHAR(30),
    result     VARCHAR(16)  NOT NULL,                 -- ok | wrong_password | wrong_totp | locked | inactive | unknown_user
    ip         VARCHAR(45),
    user_agent VARCHAR(200),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_staff_logins_time ON staff_logins(created_at DESC);

-- Nhật ký kiểm toán: chỉ ghi thêm, mỗi dòng mang mã băm của dòng trước (sửa/xoá 1 dòng là chuỗi băm gãy)
ALTER TABLE audit_logs ALTER COLUMN target TYPE VARCHAR(80);
ALTER TABLE audit_logs ALTER COLUMN detail TYPE VARCHAR(1000);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS role      VARCHAR(12);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS before    JSONB;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS after     JSONB;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS prev_hash CHAR(64);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS hash      CHAR(64);

CREATE OR REPLACE FUNCTION audit_logs_guard() RETURNS trigger AS $$
BEGIN
    -- Cho phép đúng 1 việc: niêm phong (gắn mã băm) các dòng cũ có từ trước khi bật chuỗi băm
    IF TG_OP = 'UPDATE' AND OLD.hash IS NULL AND NEW.hash IS NOT NULL
       AND NEW.id = OLD.id AND NEW.action = OLD.action AND NEW.created_at = OLD.created_at THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'audit_logs la nhat ky chi ghi them, khong duoc sua hoac xoa';
END;
$$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_logs_guard ON audit_logs;
CREATE TRIGGER trg_audit_logs_guard BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_guard();

-- Yêu cầu chờ phê duyệt (người lập – người duyệt)
CREATE TABLE IF NOT EXISTS approvals (
    id           BIGSERIAL PRIMARY KEY,
    code         VARCHAR(20)  NOT NULL UNIQUE,
    type         VARCHAR(20)  NOT NULL,               -- loan_decision | credit_decision | customer_unlock | refund | broadcast | param_change
    status       VARCHAR(10)  NOT NULL DEFAULT 'pending', -- pending | approved | rejected | cancelled
    level        VARCHAR(12)  NOT NULL,               -- cấp duyệt tối thiểu: supervisor | director
    maker_id     BIGINT       NOT NULL REFERENCES staff(id),
    checker_id   BIGINT       REFERENCES staff(id),
    user_id      BIGINT,                              -- khách hàng liên quan (nếu có)
    ref_type     VARCHAR(20),
    ref_id       BIGINT,
    amount       BIGINT       NOT NULL DEFAULT 0,
    summary      VARCHAR(300) NOT NULL,
    payload      JSONB        NOT NULL DEFAULT '{}',
    maker_note   VARCHAR(500),
    checker_note VARCHAR(500),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at   TIMESTAMPTZ,
    CONSTRAINT approvals_four_eyes CHECK (checker_id IS NULL OR checker_id <> maker_id)
);
CREATE INDEX IF NOT EXISTS idx_approvals_status ON approvals(status, id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_approvals_pending ON approvals(type, ref_type, ref_id) WHERE status = 'pending' AND ref_id IS NOT NULL;

-- Tra soát / khiếu nại giao dịch
CREATE TABLE IF NOT EXISTS cases (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(20)   NOT NULL UNIQUE,
    user_id       BIGINT        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    tx_id         BIGINT,
    category      VARCHAR(20)   NOT NULL,             -- wrong_recipient | not_received | double_charge | unauthorized | other
    description   VARCHAR(1000) NOT NULL,
    status        VARCHAR(12)   NOT NULL DEFAULT 'open', -- open | processing | resolved | rejected
    assignee_id   BIGINT        REFERENCES staff(id),
    resolution    VARCHAR(1000),
    refund_amount BIGINT        NOT NULL DEFAULT 0,
    due_at        TIMESTAMPTZ   NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    resolved_at   TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_cases_status ON cases(status, due_at);
CREATE INDEX IF NOT EXISTS idx_cases_user ON cases(user_id, id DESC);
CREATE TABLE IF NOT EXISTS case_events (
    id         BIGSERIAL PRIMARY KEY,
    case_id    BIGINT        NOT NULL REFERENCES cases(id) ON DELETE CASCADE,
    actor      VARCHAR(8)    NOT NULL,                -- customer | staff | system
    staff_id   BIGINT,
    staff_name VARCHAR(100),
    internal   BOOLEAN       NOT NULL DEFAULT false,  -- ghi chú nội bộ: khách không thấy
    body       VARCHAR(1000) NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_case_events ON case_events(case_id, id);

-- Cảnh báo giao dịch đáng ngờ (bộ quy tắc chạy nền)
CREATE TABLE IF NOT EXISTS alerts (
    id           BIGSERIAL PRIMARY KEY,
    rule         VARCHAR(20)  NOT NULL,               -- large_tx | velocity | structuring | new_account
    severity     VARCHAR(6)   NOT NULL,               -- high | medium | low
    user_id      BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    tx_id        BIGINT,
    detail       VARCHAR(500) NOT NULL,
    status       VARCHAR(10)  NOT NULL DEFAULT 'open', -- open | cleared | confirmed
    handled_by   BIGINT       REFERENCES staff(id),
    handled_note VARCHAR(500),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    handled_at   TIMESTAMPTZ
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_alerts_rule_tx ON alerts(rule, tx_id);
CREATE INDEX IF NOT EXISTS idx_alerts_status ON alerts(status, id DESC);

-- Ghi chú nội bộ về khách hàng
CREATE TABLE IF NOT EXISTS customer_notes (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    staff_id   BIGINT        NOT NULL REFERENCES staff(id),
    staff_name VARCHAR(100)  NOT NULL,
    body       VARCHAR(1000) NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_customer_notes ON customer_notes(user_id, id DESC);

-- Tham số hệ thống (đổi giá trị phải qua phê duyệt) và trạng thái của các việc chạy nền
CREATE TABLE IF NOT EXISTS params (
    key        VARCHAR(40) PRIMARY KEY,
    value      NUMERIC     NOT NULL,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS system_state (
    key   VARCHAR(40) PRIMARY KEY,
    value BIGINT      NOT NULL DEFAULT 0
);

-- Tín dụng: điểm thẩm định lúc nộp hồ sơ, lãi phạt quá hạn đã thu, mốc đã nhắc nợ
ALTER TABLE loans ADD COLUMN IF NOT EXISTS score        JSONB;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS late_fee_paid BIGINT NOT NULL DEFAULT 0;
ALTER TABLE loans ADD COLUMN IF NOT EXISTS reminded_for VARCHAR(30);

-- =====================================================================
-- Bổ sung tháng 12/2026: hoá đơn tự động, tiết kiệm đáo hạn, thẻ tín dụng, giấy tờ hồ sơ, ưu đãi
-- =====================================================================

-- Hoá đơn trả bằng thẻ tín dụng không có dòng sổ cái tài khoản nên lưu riêng mã giao dịch thẻ
ALTER TABLE bills ADD COLUMN IF NOT EXISTS paid_card_tx_id BIGINT;

-- Đăng ký tự động thanh toán hoá đơn theo mã khách hàng
CREATE TABLE IF NOT EXISTS bill_autopay (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    service       VARCHAR(10) NOT NULL,
    customer_code VARCHAR(20) NOT NULL,
    enabled       BOOLEAN     NOT NULL DEFAULT true,
    last_bill_id  BIGINT,                 -- hoá đơn gần nhất hệ thống đã thử trích
    last_result   VARCHAR(15),            -- paid | insufficient
    last_run_at   TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, service, customer_code)
);

-- Sổ tiết kiệm: theo dõi lãi đã trả hằng tháng và số lần tái tục
ALTER TABLE savings ADD COLUMN IF NOT EXISTS months_paid   INT    NOT NULL DEFAULT 0;
ALTER TABLE savings ADD COLUMN IF NOT EXISTS interest_paid BIGINT NOT NULL DEFAULT 0;
ALTER TABLE savings ADD COLUMN IF NOT EXISTS renewals      INT    NOT NULL DEFAULT 0;

-- Giao dịch thẻ tín dụng (không đi qua tài khoản thanh toán, chỉ làm tăng / giảm dư nợ thẻ)
CREATE TABLE IF NOT EXISTS card_transactions (
    id            BIGSERIAL PRIMARY KEY,
    card_id       BIGINT       NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
    code          VARCHAR(20)  NOT NULL UNIQUE,
    kind          VARCHAR(10)  NOT NULL,       -- purchase | payment | interest | fee
    amount        BIGINT       NOT NULL CHECK (amount > 0),
    merchant      VARCHAR(100),
    note          VARCHAR(200),
    balance_after BIGINT       NOT NULL,       -- dư nợ thẻ sau giao dịch
    tx_id         BIGINT REFERENCES transactions(id),  -- dòng sổ cái tài khoản khi trả nợ thẻ
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_card_tx_card ON card_transactions(card_id, id DESC);

-- Sao kê thẻ tín dụng: chốt ngày 25 hằng tháng, hạn thanh toán ngày 10 tháng sau
CREATE TABLE IF NOT EXISTS card_statements (
    id          BIGSERIAL PRIMARY KEY,
    card_id     BIGINT      NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
    period_from DATE        NOT NULL,
    period_to   DATE        NOT NULL,          -- ngày chốt sao kê
    due_date    DATE        NOT NULL,
    opening     BIGINT      NOT NULL DEFAULT 0, -- dư nợ kỳ trước chuyển sang
    spending    BIGINT      NOT NULL DEFAULT 0,
    payments    BIGINT      NOT NULL DEFAULT 0,
    charges     BIGINT      NOT NULL DEFAULT 0, -- lãi + phí phát sinh trong kỳ
    balance     BIGINT      NOT NULL,           -- dư nợ cuối kỳ
    min_due     BIGINT      NOT NULL,           -- số tiền thanh toán tối thiểu
    paid        BIGINT      NOT NULL DEFAULT 0, -- đã trả sau ngày chốt
    status      VARCHAR(10) NOT NULL DEFAULT 'due', -- due | partial | paid | overdue | closed (đã có sao kê mới hơn)
    assessed    BOOLEAN     NOT NULL DEFAULT false, -- đã tính lãi / phí chậm trả sau hạn
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (card_id, period_to)
);

ALTER TABLE card_statements ADD COLUMN IF NOT EXISTS reminded BOOLEAN NOT NULL DEFAULT false;  -- đã nhắc trước hạn

-- Giấy tờ khách tải lên kèm hồ sơ vay / hồ sơ thẻ tín dụng (file nằm trong thư mục uploads, không công khai)
CREATE TABLE IF NOT EXISTS documents (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind          VARCHAR(20)  NOT NULL,       -- salary | contract | business_license | lease | other
    original_name VARCHAR(150) NOT NULL,
    mime          VARCHAR(40)  NOT NULL,
    size          INT          NOT NULL,
    file_path     VARCHAR(200) NOT NULL,
    loan_id       BIGINT REFERENCES loans(id) ON DELETE SET NULL,
    credit_app_id BIGINT REFERENCES credit_applications(id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_documents_loan ON documents(loan_id);
CREATE INDEX IF NOT EXISTS idx_documents_credit ON documents(credit_app_id);

-- Chương trình ưu đãi hiển thị trong app (nhân viên lập, kiểm soát viên duyệt)
CREATE TABLE IF NOT EXISTS promotions (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(20)  NOT NULL UNIQUE,
    title       VARCHAR(100) NOT NULL,
    summary     VARCHAR(160) NOT NULL,
    body        VARCHAR(1500) NOT NULL,
    category    VARCHAR(12)  NOT NULL DEFAULT 'other',  -- card | loan | savings | payment | other
    starts_on   DATE         NOT NULL,
    ends_on     DATE         NOT NULL,
    status      VARCHAR(10)  NOT NULL DEFAULT 'active', -- active | ended
    created_by  BIGINT REFERENCES staff(id),
    approved_by BIGINT REFERENCES staff(id),
    ended_by    BIGINT REFERENCES staff(id),
    ended_at    TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Danh mục sản phẩm vay hiện trên app. Kiểm soát viên đề xuất thêm / sửa / ngừng trên web nội bộ, Giám đốc chi nhánh
-- duyệt thì mới ghi vào bảng này. kind quyết định mẫu hồ sơ khách phải khai: consumer (thu nhập cá nhân) hoặc business
-- (hộ kinh doanh, được dùng tài sản đảm bảo). Khoản vay đã giải ngân giữ lãi suất riêng của nó (cột loans.rate), đổi
-- lãi suất sản phẩm chỉ áp dụng cho hồ sơ nộp sau.
-- created_by / approved_by cố ý không đặt khoá ngoại tới staff: bộ kiểm thử TRUNCATE staff CASCADE sẽ xoá luôn bảng
-- nào tham chiếu tới staff, mà danh mục sản phẩm thì không được mất.
CREATE TABLE IF NOT EXISTS loan_products (
    key         VARCHAR(10)  PRIMARY KEY,                 -- consumer | business | sp3, sp4... (sản phẩm thêm sau)
    kind        VARCHAR(10)  NOT NULL,                    -- consumer | business
    name        VARCHAR(60)  NOT NULL,
    rate        NUMERIC(4,1) NOT NULL,                    -- %/năm
    terms       INT[]        NOT NULL,                    -- các kỳ hạn cho chọn (tháng)
    min_amount  BIGINT       NOT NULL,
    max_amount  BIGINT       NOT NULL,
    status      VARCHAR(10)  NOT NULL DEFAULT 'active',   -- active | stopped (ngừng nhận hồ sơ mới)
    created_by  BIGINT,
    approved_by BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
INSERT INTO loan_products (key, kind, name, rate, terms, min_amount, max_amount) VALUES
    ('consumer', 'consumer', 'Vay tiêu dùng tín chấp', 12, '{6,12,24,36}', 10000000, 300000000),
    ('business', 'business', 'Vay vốn kinh doanh', 10.5, '{12,24,36,60}', 10000000, 1000000000)
ON CONFLICT (key) DO NOTHING;
CREATE SEQUENCE IF NOT EXISTS loan_product_seq START 3;

-- Phần hoàn tiền của chương trình ưu đãi. apply_to để trống = chương trình chỉ là thông báo, không hoàn tiền.
-- Tiền hoàn lấy từ ngân sách (budget) mà kiểm soát viên đã duyệt cho chương trình; spent = số đã chi.
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS apply_to VARCHAR(10);      -- bill | electric | water | internet | tv | topup
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS percent NUMERIC(4,1);       -- % hoàn trên số tiền thanh toán
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS max_per_tx BIGINT;          -- hoàn tối đa cho 1 giao dịch
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS per_customer INT;           -- số lần hoàn tối đa cho 1 khách
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS budget BIGINT;              -- tổng ngân sách chương trình
ALTER TABLE promotions ADD COLUMN IF NOT EXISTS spent BIGINT NOT NULL DEFAULT 0;

-- Mỗi lần hoàn tiền của 1 chương trình (để đếm số lần của từng khách và đối chiếu số đã chi)
CREATE TABLE IF NOT EXISTS promotion_rewards (
    id            BIGSERIAL PRIMARY KEY,
    promotion_id  BIGINT      NOT NULL REFERENCES promotions(id),
    user_id       BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    amount        BIGINT      NOT NULL CHECK (amount > 0),
    base_amount   BIGINT      NOT NULL,                  -- số tiền của giao dịch được hoàn
    source_ref    VARCHAR(20) NOT NULL,                  -- mã giao dịch thanh toán được hoàn
    tx_id         BIGINT      REFERENCES transactions(id),  -- bút toán cộng tiền hoàn vào tài khoản
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_promo_rewards ON promotion_rewards(promotion_id, user_id);

-- Nhật ký hỏi đáp của Trợ lý AI (để ngân hàng giám sát chất lượng trả lời); helpful = đánh giá của khách
CREATE TABLE IF NOT EXISTS assistant_logs (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question   VARCHAR(500) NOT NULL,
    answer     VARCHAR(2000) NOT NULL,
    source     VARCHAR(12)  NOT NULL,          -- openrouter | gemini | rules
    actions    VARCHAR(100),
    ms         INT          NOT NULL DEFAULT 0, -- thời gian trả lời
    helpful    BOOLEAN,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_assistant_logs_time ON assistant_logs(created_at DESC);
-- Mở hội thoại của 1 khách trên web nội bộ: lấy theo khách, mới nhất trước
CREATE INDEX IF NOT EXISTS idx_assistant_logs_user ON assistant_logs(user_id, id DESC);
