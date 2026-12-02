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

## Database

Script MySQL theo ERD nằm ở [`database/mysql`](database/mysql/README.md): `V1__create_tables.sql` (48 bảng),
`V2__add_foreign_keys.sql` (92 khoá ngoại), `V3__seed_reference_data.sql` (5 vai trò, cấu hình hệ thống, kho thuốc,
khu cách ly). Entity trong `entity/` khớp đúng các bảng này.

Tạo database `rtms` đúng ERD (khuyên dùng, nhất là khi database cũ do bản trước tự sinh):

```powershell
$mysql = "C:Program FilesMySQLMySQL Server 8.4inmysql.exe"
& $mysql -u root -p -e "DROP DATABASE IF EXISTS rtms; CREATE DATABASE rtms CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
Get-Content databasemysqlV1__create_tables.sql -Raw | & $mysql -u root -p --default-character-set=utf8mb4 rtms
Get-Content databasemysqlV2__add_foreign_keys.sql -Raw | & $mysql -u root -p --default-character-set=utf8mb4 rtms
Get-Content databasemysqlV3__seed_reference_data.sql -Raw | & $mysql -u root -p --default-character-set=utf8mb4 rtms
```

Rồi chạy app: lần đầu app tự tạo tài khoản quản lý và (khi `SEED_DEMO_DATA=true`) tài khoản demo
`vet@` / `trainer@` / `groom@rtms.local` mật khẩu `Demo@123`, khu A, B với 10 ô chuồng A-01…B-05.
Muốn kiểm tra entity có khớp database không: chạy với `--spring.jpa.hibernate.ddl-auto=validate`.
Thêm bảng/cột mới thì viết file `V4__...sql`, không sửa V1–V3.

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
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_PHONE` (10 số, mặc định `0900000000`), `SEED_DEMO_DATA`, `PORT`.

## Test

`mvn test` (dùng H2 trong bộ nhớ, không cần MySQL).
