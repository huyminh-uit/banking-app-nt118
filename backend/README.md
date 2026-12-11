# Banking App - Backend (NodeJS + PostgreSQL)

Backend REST API cho app Banking App (đồ án NT118). App Android gọi API bằng Retrofit, backend chạy trên VPS Azure (Ubuntu) sau Nginx + HTTPS.

## Công nghệ

- NodeJS 20 + Express
- PostgreSQL 14+ (tiền lưu `BIGINT`, đơn vị VND)
- JWT: access token 15 phút + refresh token 30 ngày (lưu dạng băm, có danh sách thiết bị, đăng xuất từ xa được)
- bcrypt cho mật khẩu và mã PIN
- OTP 6 số gửi qua email (Gmail SMTP), hết hạn 5 phút, sai 5 lần phải xin mã mới
- pm2 giữ API luôn chạy, Nginx reverse proxy, Let's Encrypt cho HTTPS

## Cấu trúc thư mục

```
backend/
├── src/
│   ├── server.js            # chạy server
│   ├── app.js               # khai báo route, middleware
│   ├── config.js, db.js
│   ├── middleware/          # kiểm tra token, xử lý lỗi
│   ├── routes/              # auth, me, home, transfers, transactions, recipients, notifications,
│   │                        # payments, savings, insights, banks, cards, loans, wallets, ekyc, face,
│   │                        # chat, cases, documents, promotions, assistant
│   ├── admin/               # API web nội bộ: đăng nhập nhân viên, phân quyền, phê duyệt, nghiệp vụ, báo cáo
│   ├── services/            # ledger (sổ cái), limits (hạn mức ngày), credit (thẻ tín dụng), llm (trợ lý AI),
│   │                        # pin, otp, notify, push, face, uploads, scoring
│   └── utils/
├── db/
│   ├── schema.sql           # cấu trúc bảng
│   ├── migrate.js           # npm run db:init
│   └── seed.js              # npm run db:seed (3 tài khoản của nhóm + lịch sử giao dịch)
├── scripts/
│   ├── setup-server.sh      # cài VPS lần đầu
│   ├── deploy.sh            # cập nhật bản mới (GitHub Actions cũng gọi file này)
│   ├── smoke-test.js        # chạy thử các luồng chính (65 kiểm tra)
│   └── full-test.js         # kiểm tra toàn bộ chức năng + web nội bộ (chỉ chạy ở CSDL localhost)
├── postman/BankingApp.postman_collection.json
└── ecosystem.config.js      # cấu hình pm2
```

## Chạy trên máy mình (để code / test)

> Hướng dẫn từng bước cho người chạy lại lần đầu (kèm app Android và Postman): xem `HUONG_DAN_CHAY_LAI.md` ở thư mục gốc.

1. Cài NodeJS 20 và PostgreSQL. Tạo database:
   ```sql
   CREATE USER bankapp WITH PASSWORD 'bankapp';
   CREATE DATABASE bankapp OWNER bankapp;
   ```
2. Trong thư mục `backend`:
   ```bash
   cp .env.example .env        # sửa DATABASE_URL, JWT_SECRET (NODE_ENV=development)
   npm install
   npm run db:init
   npm run db:seed
   npm run dev
   ```
3. Kiểm tra: mở `http://localhost:3000/api/v1/health`.
   Muốn có web nội bộ ở `http://localhost:3000/admin` thì build trước khi chạy server: `cd ../admin-web && npm install && npm run build`.
4. Chạy test tự động: `npm run test:api` (cần CSDL vừa seed, chưa cấu hình SMTP để đọc OTP từ log).
5. App Android chạy trên máy ảo: sửa `API_BASE_URL=http://10.0.2.2:3000/api/v1/` trong `gradle.properties` rồi Sync Gradle.

> Chưa điền SMTP thì mã OTP được in ra terminal đang chạy `npm run dev` (dòng `[MAIL]`).

## Deploy lên VPS Azure

### 1. Tạo máy ảo

- Azure Portal → Virtual machines → Create: Ubuntu Server 22.04/24.04, size B1s hoặc B2s (gói Azure for Students đủ dùng).
- Authentication: SSH public key, user `azureuser`.
- Inbound ports: mở **22, 80, 443**.
- Tạo xong vào VM → Overview → **DNS name** → đặt tên, vd `bankingapp-nt118` → được tên miền
  `bankingapp-nt118.southeastasia.cloudapp.azure.com` (chữ `southeastasia` tuỳ vùng đã chọn).

### 2. Chuẩn bị Gmail gửi OTP

Dùng 1 tài khoản Gmail của nhóm: bật **Xác minh 2 bước** → vào https://myaccount.google.com/apppasswords tạo **Mật khẩu ứng dụng** (16 ký tự). Lúc chạy `setup-server.sh` sẽ được hỏi.

### 3. Cài đặt (chạy 1 lần)

```bash
ssh azureuser@bankingapp-nt118.southeastasia.cloudapp.azure.com
curl -fsSL -o setup-server.sh https://raw.githubusercontent.com/<repo>/main/backend/scripts/setup-server.sh
# (repo private thì copy file lên bằng: scp backend/scripts/setup-server.sh azureuser@<ten-mien>:~)
sudo bash setup-server.sh bankingapp-nt118.southeastasia.cloudapp.azure.com <email-cua-nhom> git@github.com:huyminh-uit/banking-app-nt118.git
```

Script sẽ:
1. Cài Node 20, PostgreSQL, Nginx, pm2, certbot; đặt múi giờ Việt Nam.
2. Tạo database + mật khẩu ngẫu nhiên.
3. Tạo **deploy key** → in ra khoá, copy vào GitHub: repo → Settings → Deploy keys → Add (không cần quyền ghi) → quay lại nhấn Enter.
4. Clone code, tạo `backend/.env` (JWT_SECRET ngẫu nhiên), hỏi Gmail/mật khẩu ứng dụng và email nhận OTP của 3 tài khoản nhóm.
5. Tạo bảng, nạp dữ liệu ban đầu, chạy API bằng pm2, cấu hình Nginx, tường lửa, xin chứng chỉ HTTPS.

Xong thì kiểm tra: `curl https://<ten-mien>/api/v1/health`

### 4. Cập nhật bản mới

Cách 1 – tự động: push code lên nhánh `main` (có thay đổi trong `backend/`) → GitHub Actions SSH vào VM chạy `deploy.sh`.
Bật 1 lần: trên GitHub bấm **Add file → Create new file**, đặt tên `.github/workflows/deploy.yml`, dán nội dung file
`backend/scripts/github-deploy.yml` rồi Commit. Sau đó thêm 3 secret (Settings → Secrets and variables → Actions):

| Secret | Giá trị |
|---|---|
| `VPS_HOST` | tên miền VM |
| `VPS_USER` | `azureuser` |
| `VPS_KEY` | nội dung private key SSH dùng để đăng nhập VM |

Cách 2 – bằng tay: `ssh` vào VM rồi chạy `bash ~/banking-app/backend/scripts/deploy.sh`

### Lệnh hay dùng trên VM

```bash
pm2 status                     # xem API có chạy không
pm2 logs banking-api           # xem log (lỗi, OTP khi chưa cấu hình SMTP)
pm2 restart banking-api        # khởi động lại sau khi sửa .env
nano ~/banking-app/backend/.env
cd ~/banking-app/backend && npm run db:seed -- --reset   # xoá sạch, nạp lại dữ liệu ban đầu
```

## Tài khoản có sẵn (sau khi seed)

| Chủ tài khoản | SĐT đăng nhập | Số tài khoản |
|---|---|---|
| VƯƠNG HUY MINH | 0901234567 | 1029384756 |
| PHẠM BẢO DUY | 0987654321 | 5566778890 |
| THÁI HOÀNG NHI | 0912345678 | 1122334455 |

Mật khẩu và mã PIN lấy theo `SEED_PASSWORD`, `SEED_PIN` trong `.env` (mặc định `Bank@2026` / `135790`).
Tài khoản ngân hàng khác để thử chuyển liên ngân hàng: Vietcombank `1023456789`, MB `0909123456`, Techcombank `1903668899`, ACB `2468013579`.

Mở tài khoản mới trong app được tặng 10.000.000 VND; chưa xác thực CCCD thì chỉ chuyển tối đa 5 triệu/ngày.

## Danh sách API (`/api/v1`)

Các API có 🔒 cần header `Authorization: Bearer <accessToken>`.

### Authentication
| Method | Đường dẫn | Mô tả |
|---|---|---|
| POST | `/auth/otp` | Gửi OTP mở tài khoản / quên mật khẩu (`purpose`: `register` \| `reset_password`) |
| POST | `/auth/otp/verify` | Kiểm tra OTP → `verifyToken` (10 phút) |
| POST | `/auth/register` | Mở tài khoản (cần `verifyToken`, tạo luôn mã PIN) |
| POST | `/auth/login` | Đăng nhập bằng SĐT + mật khẩu (sai 5 lần khoá 15 phút) |
| POST | `/auth/refresh` | Đổi refresh token lấy access token mới |
| POST | `/auth/password/reset` | Đặt lại mật khẩu sau OTP (đăng xuất mọi thiết bị) |
| POST | `/auth/logout` 🔒 | Đăng xuất phiên hiện tại |

### User Profile
| Method | Đường dẫn | Mô tả |
|---|---|---|
| GET | `/me` 🔒 | Thông tin cá nhân |
| POST | `/me/otp` 🔒 | Gửi OTP đổi email / SĐT / mật khẩu |
| PUT | `/me/email`, `/me/phone` 🔒 | Đổi email / SĐT (cần `verifyToken`) |
| POST | `/me/password/check` 🔒 | Kiểm tra mật khẩu hiện tại |
| PUT | `/me/password` 🔒 | Đổi mật khẩu (OTP + mật khẩu cũ), không trùng 3 mật khẩu gần nhất |
| POST | `/me/pin/verify` 🔒 | Kiểm tra PIN → `pinToken` (5 phút, dùng 1 lần). Sai 3 lần khoá 30 phút |
| PUT | `/me/pin` 🔒 | Đổi mã PIN |
| GET/PUT | `/me/limits` 🔒 | Xem / đổi hạn mức chuyển tiền ngày |
| GET | `/me/sessions` 🔒 | Thiết bị đang đăng nhập |
| DELETE | `/me/sessions/:id` 🔒 | Đăng xuất 1 thiết bị |
| POST | `/me/ekyc` 🔒 | Gửi thông tin CCCD |

### Home
| Method | Đường dẫn | Mô tả |
|---|---|---|
| GET | `/home` 🔒 | Tên, số tài khoản, số dư, 5 giao dịch gần nhất, số thông báo chưa đọc |
| GET | `/banks` | Danh sách ngân hàng |
| GET | `/accounts/lookup?bankCode=&accountNo=` 🔒 | Tra tên người nhận |
| POST | `/transfers` 🔒 | Chuyển tiền (cần `pinToken`; trên 10 triệu cần `faceVerified`; `idempotencyKey` chống trừ tiền 2 lần) |
| GET | `/transactions` 🔒 | Lịch sử: lọc `from`, `to`, `direction`, `category`, `q`, phân trang `before`, `limit` |
| GET | `/transactions/summary?month=YYYY-MM` 🔒 | Tổng thu/chi theo tháng và theo danh mục |
| GET/PATCH | `/transactions/:id` 🔒 | Chi tiết / sửa danh mục |
| GET/POST/DELETE | `/recipients` 🔒 | Danh bạ người nhận; `/recipients/recent` người nhận gần đây |
| GET | `/notifications` 🔒 | Thông báo; `/notifications/since/:id` thông báo mới; `POST /notifications/read-all` |

### Thanh toán, tiết kiệm, phân tích
| Method | Đường dẫn | Mô tả |
|---|---|---|
| GET | `/payments/bills`, `/payments/bills/lookup` 🔒 | Hoá đơn của tôi / tra theo mã khách hàng |
| POST | `/payments/bills/:id/pay` 🔒 | Thanh toán hoá đơn |
| POST | `/payments/topup` 🔒 | Nạp tiền điện thoại (chiết khấu 2%) |
| GET/POST | `/savings` 🔒 | Danh sách / mở sổ tiết kiệm; `POST /savings/:code/close` tất toán |
| GET | `/insights` 🔒 | Ngân sách và nhận xét chi tiêu tháng này |
| POST | `/insights/ask` 🔒 | Hỏi về chi tiêu (dùng LLM nếu có khoá, không thì trả lời từ số liệu) |
| GET/PUT | `/payments/autopay` 🔒 | Xem / bật tắt tự động thanh toán hoá đơn theo mã khách hàng |

`POST /payments/bills/:id/pay` và `POST /payments/topup` nhận thêm `cardId` để trả bằng thẻ tín dụng thay vì tài khoản thanh toán.
Hạn mức ngày tính chung cho chuyển tiền, nạp ví, hoá đơn và nạp điện thoại (`services/limits.js`).

### Thẻ, vay, ví, eKYC (bản cuối kỳ)
| Method | Đường dẫn | Mô tả |
|---|---|---|
| GET/POST | `/cards` 🔒 | Danh sách thẻ / mở thẻ ghi nợ; `/cards/:id/lock`, `unlock`, `report-lost`, `reissue`, `PUT /cards/:id/pin`, `PATCH /cards/:id` |
| POST | `/cards/credit-applications` 🔒 | Nộp hồ sơ thẻ tín dụng (bắt buộc `documentIds` có sao kê lương) |
| GET | `/cards/:id/credit` 🔒 | Thẻ tín dụng: dư nợ, sao kê, giao dịch thẻ |
| POST | `/cards/:id/repay` 🔒 | Trả nợ thẻ tín dụng từ tài khoản thanh toán (cần `pinToken`) |
| POST | `/documents` 🔒 | Tải giấy tờ hồ sơ (multipart `file` + `kind`), trả về `id` để gửi kèm hồ sơ; `DELETE /documents/:id` |
| GET/POST | `/loans` 🔒 | Khoản vay / nộp hồ sơ (ký bằng OTP, bắt buộc `documentIds`); `/loans/:code/pay`, `settle`, `cancel`, `PATCH /loans/:code` |
| GET/POST | `/wallets` 🔒 | Ví liên kết; `/wallets/:wallet/topup`, `withdraw`, `PATCH`, `DELETE` |
| GET/POST | `/me/ekyc` 🔒 | Trạng thái / gửi hồ sơ eKYC (3 ảnh) |
| POST | `/face/verify` 🔒, `/auth/face-login` | So khớp khuôn mặt với ảnh eKYC |

### Hỗ trợ
| Method | Đường dẫn | Mô tả |
|---|---|---|
| GET/POST | `/chat/messages` 🔒 | Chat với nhân viên; `POST /chat/images` gửi ảnh |
| GET/POST | `/cases` 🔒 | Tra soát giao dịch; `GET /cases/:code`, `POST /cases/:code/reply` |
| GET | `/promotions` 🔒 | Ưu đãi đang áp dụng (đã được duyệt trên web nội bộ) |
| POST | `/assistant/chat` 🔒 | Trợ lý AI: máy chủ gom số liệu của khách rồi hỏi LLM; `POST /assistant/feedback` đánh giá câu trả lời |

### Việc máy chủ tự chạy mỗi giờ (`src/server.js`)
- Tiết kiệm: trả lãi hằng tháng, đáo hạn, tái tục (`routes/savings.js` → `processDue`).
- Hoá đơn: nhận hoá đơn kỳ mới (giả lập nhà cung cấp) và tự động thanh toán theo đăng ký (`routes/payments.js`).
- Thẻ tín dụng: chốt sao kê ngày 25, nhắc trước hạn 3 ngày, tính lãi / phí chậm trả sau hạn thanh toán (ngày 10 tháng sau) (`services/credit.js`).
- Khoản vay: tự trích nợ, nhắc nợ (`routes/loans.js`).

### Trợ lý AI và khoá LLM
Trợ lý dùng `OPENROUTER_API_KEY` (model đặt ở `OPENROUTER_MODEL`, mặc định `openrouter/free`); không có thì dùng `GEMINI_API_KEY`;
trống cả hai thì trả lời theo quy tắc từ số liệu thật. Khoá chỉ nằm trong `.env` trên VM. Trợ lý không thực hiện giao dịch,
chỉ trả lời và gợi ý màn hình; số thẻ / PIN / OTP khách lỡ gõ được che trước khi gửi LLM và trước khi ghi nhật ký.

### Web nội bộ (`/api/v1/admin`, giao diện tại `/admin`)
Đăng nhập nhân viên 2 bước (mật khẩu + mã Authenticator), phân quyền theo 7 chức danh, duyệt 2 lớp. Ngoài các phần đã có
(khách hàng, eKYC, tín dụng, thẻ, tra soát, giám sát giao dịch, báo cáo, nhật ký, tham số) còn có: giấy tờ hồ sơ
(`GET /admin/documents/:id`), dư nợ thẻ tín dụng (`GET /admin/cards/:id/credit`), chương trình ưu đãi (`/admin/promotions`),
giám sát Trợ lý AI (`GET /admin/assistant`).

Lỗi luôn trả về dạng:
```json
{ "error": { "code": "INSUFFICIENT_BALANCE", "message": "Số dư không đủ (khả dụng 120.000 VND)" } }
```

## Test bằng Postman

Import `postman/BankingApp.postman_collection.json` (13 thư mục, gồm cả thẻ, vay, ví, tra soát, trợ lý AI và web nội bộ) → sửa biến `baseUrl` thành `https://<ten-mien>/api/v1` → chạy **Đăng nhập** trước (token tự lưu), các API trừ tiền thì chạy **Xác thực PIN** ngay trước đó.

## Chuyển tiền được xử lý thế nào

1. App gọi `/me/pin/verify` → nhận `pinToken`.
2. App gọi `/transfers` kèm `pinToken` và `idempotencyKey` (UUID tạo 1 lần cho mỗi màn xác nhận).
3. Backend mở transaction PostgreSQL, `SELECT ... FOR UPDATE` khoá tài khoản 2 bên (theo thứ tự id để không deadlock), kiểm tra số dư, hạn mức ngày, ghi 2 dòng sổ cái (trừ người gửi, cộng người nhận) và 2 thông báo "Biến động số dư", rồi COMMIT. Lỗi ở bất kỳ bước nào thì ROLLBACK, tiền không bị trừ.
4. App người nhận hỏi `/notifications/since/:id` mỗi 8 giây khi đang mở → hiện thông báo và cập nhật số dư.
