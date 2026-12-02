# RTMS Backend

Racehorse Training Management System – Spring Boot 3.4 (Java 21) + MySQL 8 + JWT.

Cấu trúc thư mục, phân công module và quy ước làm việc: xem [CONTRIBUTING.md](CONTRIBUTING.md).

## Chạy

1. Copy `application-local.yml.example` thành `application-local.yml`, điền user/mật khẩu MySQL
   (hoặc đặt biến môi trường `DB_USERNAME` / `DB_PASSWORD`). Database `rtms` tự tạo khi chạy lần đầu.
2. Chạy `RtmsApplication` trong IntelliJ (hoặc `mvn spring-boot:run`).
3. Swagger UI: http://localhost:8080/swagger-ui.html

Tài khoản seed (phải đổi mật khẩu ở lần đăng nhập đầu): `admin@rtms.local` / `Admin@123`
(đổi bằng `ADMIN_EMAIL` / `ADMIN_PASSWORD`).

## Auth API

| Method | Path | Auth | Mô tả |
|---|---|---|---|
| POST | `/api/auth/login` | – | `{ email, password }` → JWT + thông tin user + `mustChangePassword` |
| GET | `/api/auth/me` | Bearer | Tài khoản đang đăng nhập |
| POST | `/api/auth/change-password` | Bearer | `{ currentPassword, newPassword, confirmPassword }` → JWT mới |
| POST | `/api/auth/logout` | Bearer | Huỷ token |

Luật (SRS): sai email hay sai mật khẩu báo cùng một câu; sai 5 lần khoá 5 phút; tài khoản bị vô hiệu hoá
và chủ ngựa chưa xác minh email không đăng nhập được; khi `mustChangePassword = true` chỉ gọi được
`/me`, `/change-password`, `/logout`.

## Biến môi trường

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (Base64, ≥ 256 bit), `JWT_EXPIRATION_MINUTES`,
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `PORT`.

## Test

`mvn test` (dùng H2 trong bộ nhớ, không cần MySQL).
