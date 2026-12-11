# Hướng dẫn chạy lại đồ án Banking App (NT118.R13 – Nhóm 9)

Đồ án gồm 3 phần:

| Phần | Thư mục trong bài nộp | Công nghệ |
|---|---|---|
| Backend (API) | `Source_Code/Back-end/backend` | NodeJS + Express, PostgreSQL |
| Web nội bộ cho nhân viên ngân hàng | `Source_Code/Front-end/admin-web` | React + Vite |
| Ứng dụng Android | `Source_Code/Front-end/android` | Java, Android Studio |

Có 2 cách chạy lại. Cách A nhanh, dùng server nhóm đã deploy. Cách B dựng lại toàn bộ trên máy cá nhân.

---

## Cách A – Dùng server nhóm đã deploy (khoảng 5 phút)

1. Mở project `Source_Code/Front-end/android` bằng Android Studio, chờ Sync xong rồi bấm Run. File `gradle.properties` đã trỏ sẵn tới server của nhóm:
   `API_BASE_URL=https://bankingapp-nt118.japanwest.cloudapp.azure.com/api/v1/`
2. Đăng nhập app bằng tài khoản mẫu ở mục "Tài khoản có sẵn" bên dưới.
3. Web nội bộ: mở `https://bankingapp-nt118.japanwest.cloudapp.azure.com/admin`
4. Kiểm tra API: mở `https://bankingapp-nt118.japanwest.cloudapp.azure.com/api/v1/health`

Cách này phụ thuộc vào máy ảo Azure của nhóm đang bật. Nếu không truy cập được thì dùng cách B.

---

## Cách B – Dựng lại toàn bộ trên máy cá nhân

### B0. Phần mềm cần có

- NodeJS bản 20 trở lên (https://nodejs.org)
- PostgreSQL bản 13 trở lên (nhóm dùng bản 16)
- Android Studio (để chạy app trên máy ảo)
- Postman (để thử API)

### B1. Tạo cơ sở dữ liệu

Mở **SQL Shell (psql)** (cài kèm PostgreSQL), đăng nhập bằng tài khoản `postgres`, chạy 2 dòng:

```sql
CREATE USER bankapp WITH PASSWORD 'bankapp';
CREATE DATABASE bankapp OWNER bankapp;
```

### B2. Cài và nạp dữ liệu cho backend

Mở terminal (Command Prompt) tại thư mục `Source_Code/Back-end/backend`:

```bat
copy ..\..\..\Others\configure\env-local.txt .env
npm install
npm run db:init
npm run db:seed
```

- Dòng đầu chép file cấu hình mẫu thành `backend/.env` (trên macOS / Linux dùng `cp` thay cho `copy` và dấu `/`).
- `npm run db:init` tạo toàn bộ bảng và in ra dòng `Đã tạo tài khoản web admin: admin / Admin@2026`.
- `npm run db:seed` nạp 3 tài khoản khách hàng mẫu kèm lịch sử giao dịch, hoá đơn, sổ tiết kiệm.

### B3. Build web nội bộ

Mở terminal tại thư mục `Source_Code/Front-end/admin-web`:

```bat
npm install
npm run build
```

Phải build web **trước** khi chạy server ở bước B4, vì server kiểm tra thư mục `admin-web/dist` lúc khởi động.

### B4. Chạy server

Quay lại terminal ở `Source_Code/Back-end/backend`:

```bat
npm start
```

Thấy dòng `Banking App API chạy ở cổng 3000 (development)` là được. Giữ nguyên cửa sổ này (mã OTP sẽ in ra ở đây).

Kiểm tra:

- API: mở `http://localhost:3000/api/v1/health` → thấy `"status":"ok","database":"ok"`.
- Web nội bộ: mở `http://localhost:3000/admin` → đăng nhập `admin` / `Admin@2026`. Lần đầu hệ thống bắt đổi mật khẩu (từ 10 ký tự, có chữ hoa, chữ thường, số, ký tự đặc biệt) và quét mã QR bằng Google Authenticator hoặc Microsoft Authenticator trên điện thoại.
- Tài khoản `admin` chỉ quản lý nhân viên. Muốn xem khách hàng, duyệt hồ sơ... thì vào **Tài khoản nhân viên → + Cấp tài khoản** để tạo Giao dịch viên, Kiểm soát viên..., rồi đăng nhập bằng tài khoản đó ở một cửa sổ ẩn danh.

### B5. Thử API bằng Postman

1. Import file `Others/postman/BankingApp.postman_collection.json`.
2. Sửa biến `baseUrl` của collection thành `http://localhost:3000/api/v1`.
3. Chạy thư mục **0. Demo nhanh** bằng Runner (10 request: đăng nhập, xem số dư, xác thực PIN, chuyển tiền, lịch sử...). Thư mục này không cần OTP.

### B6. Chạy app Android trên máy ảo

1. Mở `Source_Code/Front-end/android` bằng Android Studio.
2. Mở file `gradle.properties`, sửa dòng cuối thành:
   `API_BASE_URL=http://10.0.2.2:3000/api/v1/`
   (`10.0.2.2` là địa chỉ để máy ảo Android gọi về máy tính đang chạy server.)
3. Bấm **Sync Now**, rồi Run trên máy ảo (Android 8.0 trở lên).
4. Đăng nhập bằng tài khoản mẫu.

Lưu ý: app chỉ cho phép gọi HTTP tới `10.0.2.2` (máy ảo). Chạy trên điện thoại thật thì dùng server HTTPS của nhóm như cách A.

### Mã OTP khi chạy trên máy cá nhân

File cấu hình mẫu không có tài khoản gửi email, nên mã OTP không gửi đi mà in ra cửa sổ đang chạy `npm start`, ngay dưới dòng bắt đầu bằng `[MAIL]`:

```
[MAIL] (chưa cấu hình SMTP) to=minh@example.com subject="Mã xác thực đổi mật khẩu"
        Mã xác thực Banking App của bạn là:
        090145
```

---

## Tài khoản có sẵn

Ứng dụng (sau khi chạy `npm run db:seed`):

| Chủ tài khoản | Số điện thoại đăng nhập | Mật khẩu | Mã PIN | Số tài khoản |
|---|---|---|---|---|
| VƯƠNG HUY MINH | 0901234567 | Bank@2026 | 135790 | 1029384756 |
| PHẠM BẢO DUY | 0987654321 | Bank@2026 | 135790 | 5566778890 |
| THÁI HOÀNG NHI | 0912345678 | Bank@2026 | 135790 | 1122334455 |

Web nội bộ: `admin` / `Admin@2026` (mật khẩu tạm, bắt đổi ở lần đăng nhập đầu).

Tài khoản ở ngân hàng khác để thử chuyển liên ngân hàng: Vietcombank `1023456789`, MB `0909123456`, Techcombank `1903668899`, ACB `2468013579`.

## Những phần cần dịch vụ bên ngoài

Các phần sau cần khoá riêng của nhóm nên khi chạy trên máy cá nhân sẽ hoạt động ở chế độ thay thế, các chức năng khác không bị ảnh hưởng:

| Phần | Khi chạy trên máy cá nhân | Trên server của nhóm |
|---|---|---|
| Gửi OTP qua email | In mã ra cửa sổ server | Gửi email thật qua Gmail |
| Trợ lý AI | Trả lời bằng bộ câu soạn sẵn theo số liệu của khách | Gọi mô hình ngôn ngữ qua OpenRouter |
| Thông báo đẩy | Không có (chỉ có thông báo trong app) | Chưa cấu hình Firebase |

Chuyển tiền liên ngân hàng, tra cứu tín dụng CIC, đối chiếu CCCD với CSDL dân cư, ví điện tử và nhà cung cấp hoá đơn là giả lập phía ngân hàng, không kết nối hệ thống thật.

## Gặp lỗi thường thấy

- `Thiếu biến môi trường DATABASE_URL`: chưa có file `.env` trong thư mục `backend` (làm lại dòng `copy` ở bước B2).
- `password authentication failed for user "bankapp"`: mật khẩu ở bước B1 khác `bankapp`; sửa lại dòng `DATABASE_URL` trong `.env` cho khớp.
- Mở `http://localhost:3000/admin` báo `NOT_FOUND`: chưa build web trước khi chạy server. Làm bước B3 rồi tắt server (Ctrl + C) và chạy lại `npm start`.
- App báo không kết nối được: kiểm tra `API_BASE_URL` trong `gradle.properties` có dấu `/` ở cuối, và đã bấm Sync sau khi sửa.
