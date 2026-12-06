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

## Quản lý tài khoản nhân viên (Club Manager)

| Method | Path | Mô tả |
|---|---|---|
| GET | `/api/staff-accounts?role=&active=&q=&page=&size=` | Danh sách tài khoản (kể cả chủ ngựa), tìm theo tên, email, số điện thoại |
| GET | `/api/staff-accounts/{id}` | Chi tiết, kèm hồ sơ nhân viên |
| POST | `/api/staff-accounts` | Tạo nhân viên → `{ account, temporaryPassword }` (201) |
| PUT | `/api/staff-accounts/{id}` | Sửa họ tên, email, số điện thoại, hồ sơ (không đổi vai trò) |
| POST | `/api/staff-accounts/{id}/reset-password` | Mật khẩu tạm mới, mở khoá đăng nhập, huỷ mọi phiên |
| GET | `/api/staff-accounts/{id}/handover` | Xem trước việc cần bàn giao, lý do chặn, người nhận hợp lệ |
| POST | `/api/staff-accounts/{id}/deactivate` | `{ handoverToUserId }` → vô hiệu hoá và bàn giao |
| POST | `/api/staff-accounts/{id}/reactivate` | Kích hoạt lại |

Luật: mật khẩu tạm 12 ký tự chỉ trả về một lần (gửi email sẽ thêm sau), người dùng phải đổi ở lần đăng nhập đầu;
không tạo tài khoản chủ ngựa ở đây, tài khoản chủ ngựa chỉ xem, vô hiệu hoá, kích hoạt lại; không xoá cứng;
bác sĩ thú y bắt buộc có số chứng chỉ hành nghề; email, số điện thoại, số chứng chỉ không trùng.
Vô hiệu hoá: không tự vô hiệu hoá mình, luôn còn ít nhất một Club Manager, chủ ngựa còn ngựa ở trung tâm
hoặc chờ nhập chuồng thì bị chặn. Nhân viên còn việc phải chọn người nhận cùng vai trò: Groom chuyển ô chuồng và
việc chăm sóc chưa làm từ hôm nay; HLV và bác sĩ chuyển ngựa đang phụ trách. Kích hoạt lại không trả việc về.
Đặt lại mật khẩu và vô hiệu hoá ghi `users.tokens_valid_after`: token cấp trước mốc này bị từ chối (401).
Bộ lọc JWT kiểm tra mốc này trong bộ nhớ (`AccountRevocations`, nạp lại từ DB khi khởi động), không đọc DB mỗi request.

## Flow 05 API (đăng ký đua và kết quả)

| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/api/races?from&to&includePast` | CM, HT, Vet, Owner | Lịch giải (mặc định từ hôm nay) |
| GET | `/api/races/{id}` | CM, HT, Vet, Owner | Chi tiết giải |
| POST/PUT/DELETE | `/api/races[/{id}]` | CM | Thêm, sửa (giải chưa diễn ra), xoá (giải chưa có lượt đăng ký) |
| GET | `/api/races/{id}/eligibility?horseId=` | HT, CM | Ngựa có đủ điều kiện không, kèm mọi lý do |
| POST | `/api/race-entries` | HT phụ trách | `{ raceId, horseId }` → chờ chủ ngựa duyệt |
| GET | `/api/race-entries?raceId&horseId&status` | CM, HT, Vet, Owner | Danh sách (chủ ngựa chỉ thấy ngựa mình) |
| POST | `/api/race-entries/{id}/approve` · `/decline` | Owner | `{ note }` tuỳ chọn; duyệt thì ghi lệ phí vào chi phí ngựa |
| POST | `/api/race-entries/{id}/cancel` | HT, CM | `{ reason }`; lệ phí chưa vào hoá đơn được xoá |
| PUT | `/api/race-entries/{id}/result` | CM | `{ finishPosition, finishTime "1:23.45", prizeAmount, notFinished }` |
| GET | `/api/horses/{horseId}/race-history` | CM, HT, Vet, Owner | Giải trước khi về trung tâm + kết quả ở trung tâm, tổng tiền thưởng |

Luật (BR-29, BR-30): ngựa phải ACTIVE, sức khoẻ Đủ điều kiện, không bị khoá tập, đúng tuổi tại ngày đua, còn hạn đăng ký,
mỗi giải một lượt còn hiệu lực. Chủ ngựa duyệt trước `approveBy` (48 giờ hoặc hạn đăng ký, lấy mốc sớm hơn), quá hạn job
15 phút tự huỷ. Hạng của giải chỉ hiển thị (ngựa chưa có hạng trong ERD). Chặn khi hoá đơn quá hạn 30 ngày (BR-50) đã có
chỗ nối trong `OverdueInvoiceCheck`, sẽ bật khi làm Flow 06. Flow 03 / ngựa rời trung tâm gọi `RaceEntryService.cancelForHorse`.

## Flow 02 API (giáo án và buổi tập huấn luyện)

| Method | Path | Role | Mô tả |
|---|---|---|---|
| GET | `/api/training-templates` | CM, HT, Vet | 5 giáo án mẫu (Nền tảng, Tăng tốc, Đỉnh cao, Giảm tải, Hồi phục) |
| POST | `/api/training-plans` | HT phụ trách | `{ horseId, templateId, startDate, endDate, goal }` → giáo án mới (201) |
| GET | `/api/training-plans?horseId&trainerId&phase&status&page&size` | CM, HT, Vet, Owner | Danh sách giáo án |
| GET | `/api/training-plans/uncovered-horses` | CM, HT | Ngựa Active + Đủ điều kiện chưa có giáo án |
| GET | `/api/training-plans/{id}` | CM, HT, Vet, Owner | Chi tiết kèm các buổi tập |
| PUT | `/api/training-plans/{id}/close` | CM, HT phụ trách | Đóng giáo án, huỷ các buổi chưa tập |
| POST | `/api/training-plans/{planId}/sessions` | HT phụ trách | Thêm buổi tập; luật BR-13/14/15, `warnings` nếu lệch giáo án mẫu (201) |
| GET | `/api/training-sessions?date=` | CM, HT, Vet, Groom | Lịch tập trong ngày (Groom chỉ thấy ngựa mình chăm) |
| GET / PUT | `/api/training-sessions/{id}` | HT phụ trách (PUT) | Xem; dời giờ/ngày hoặc sửa buổi |
| PUT | `/api/training-sessions/{id}/groom` | HT phụ trách | `{ groomId }` gán Groom chuẩn bị ngựa |
| POST | `/api/training-sessions/{id}/cancel` | HT phụ trách | `{ reason }` |
| POST | `/api/training-sessions/{id}/complete` | HT phụ trách, Groom được giao | Đánh dấu Đã tập (không trước ngày tập) |
| POST | `/api/training-sessions/{id}/evaluate` | HT phụ trách | `{ rating 1-5, comment, videoUrls }` trong 48 giờ sau buổi tập |
| POST | `/api/training-sessions/{sessionId}/vital-signs` | Vet | Nhập chỉ số sau buổi; Vừa/Nặng trong 24 giờ; vượt ngưỡng tạo cảnh báo |
| GET | `/api/threshold-alerts?horseId&handled&page&size` | CM, HT, Vet | Cảnh báo (chưa xử lý lên đầu) |
| PUT | `/api/threshold-alerts/{id}/handle` | HT, Vet | Đánh dấu đã xử lý (một lần) |
| GET | `/api/training/dashboard` | CM, HT, Vet | Lịch tập hôm nay, cảnh báo chưa xử lý, ngựa bị khoá/chấn thương/cách ly |
| GET | `/api/horses/{id}/fitness` | CM, HT, Vet, Groom, Owner | 10 buổi đã tập gần nhất kèm chỉ số và điểm (Groom/Owner chỉ ngựa của mình) |

Luật (BR-12 đến BR-18, BR-60 đến BR-62): ngựa Chấn thương/Cách ly không có giáo án; Theo dõi chỉ tập Nhẹ; bị khoá huấn luyện
không xếp buổi Vừa/Nặng; sau khi gỡ khoá giáo án kế tiếp phải bắt đầu bằng Hồi phục; cự ly 200 đến 5000 m; tối đa 2 buổi và
1 buổi Nặng mỗi ngày; hai buổi Nặng cách nhau tối thiểu 48 giờ; tải tuần (Thứ Hai đến Chủ Nhật) tăng tối đa 20% so với tuần trước;
ngựa dưới 2 tuổi không tập Nặng. Ngưỡng cảnh báo mặc định nhịp tim 220 và thân nhiệt 38,5 độ C.

Job tự động (múi giờ Asia/Ho_Chi_Minh, `TrainingJobs`): 23:59 đánh dấu Bỏ lỡ các buổi quá hạn (bù ngày cũ khi khởi động);
07:00 kiểm tra độ phủ giáo án (ngựa chưa có giáo án 3 ngày, giáo án sắp hết 3 ngày, 2 buổi Bỏ lỡ liên tiếp) và huỷ buổi
Vừa/Nặng tương lai của ngựa bị khoá. Điểm trung bình 3 buổi gần nhất thấp hoặc từ 2 cảnh báo trong 7 ngày chỉ tạo thông báo
đề xuất hạ giai đoạn cho Head Trainer, không tự sửa giáo án.

Các ngưỡng đọc từ `system_settings` (có mặc định nếu thiếu): `alert.max_heart_rate_bpm`, `alert.max_temperature_c`,
`plan.missing_alert_days`, `plan.renew_reminder_days`, `session.missed_alert_count`, `load.max_weekly_increase_pct`,
`training.min_age_heavy_years`, `plan.low_rating_avg` (mới, mặc định 2,5; thêm bằng `V4__training_flow02.sql`).
Giáo án mẫu được nạp tự động khi khởi động (`TrainingTemplateSeeder`).
Flow 03 gọi `TrainingSessionService.cancelDemandingSessions(horseId, reason)` ngay khi đặt khoá huấn luyện.

## Biến môi trường

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (Base64, ≥ 256 bit), `JWT_EXPIRATION_MINUTES`,
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_PHONE` (10 số, mặc định `0900000000`), `SEED_DEMO_DATA`, `PORT`,
`CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` (lưu ảnh và tệp).

## Test

`mvn test` (dùng H2 trong bộ nhớ, không cần MySQL).

## Deploy (Render Free + TiDB Cloud Starter, giống EXE101)

Đang chạy: https://swp391-racehorse-be.onrender.com/swagger-ui/index.html

1. **Database (TiDB Cloud Starter, miễn phí, tương thích MySQL):** tạo instance ở AWS Singapore, mở *Connect* để lấy Host / User và bấm *Generate Password*.
   Nạp V1 → V2 → V3 vào database `rtms` (database đã có từ trước thì chạy thêm V4: `-Files V4__training_flow02.sql`, chạy lại nhiều lần vẫn an toàn) (script hỏi mật khẩu trong terminal, không lưu lại):
   ```powershell
   powershell -ExecutionPolicy Bypass -File databasemysqlload-tidb.ps1 -DbHost <host> -User <prefix>.root
   ```
2. **Render → New → Web Service** → chọn repo này, nhánh `main`, *Language: Docker* (Render dùng `Dockerfile` ở gốc repo), gói Free.
3. **Environment variables** trên Render:

| Biến | Giá trị |
|---|---|
| `DB_URL` | `jdbc:mysql://<host>:4000/rtms?sslMode=VERIFY_IDENTITY&serverTimezone=Asia/Ho_Chi_Minh` |
| `DB_USERNAME` / `DB_PASSWORD` | user (`<prefix>.root`) / mật khẩu TiDB |
| `JWT_SECRET` | chuỗi Base64 ≥ 32 byte, khác bản dev |
| `ADMIN_PASSWORD` | mật khẩu tài khoản quản lý đầu tiên |
| `CORS_ORIGINS` | domain frontend, ví dụ `https://rtms-fe.vercel.app` |
| `DDL_AUTO` | `update` (giống EXE101: Hibernate tự thêm bảng/cột mới; xem CONTRIBUTING 6a) |
| `SEED_DEMO_DATA` | `false` khi chạy thật |

Render tự đặt `PORT`. Sau khi deploy: `https://<tên-service>.onrender.com/swagger-ui.html`.
Gói Free của Render ngủ sau 15 phút không có request, lần gọi đầu mất ~1 phút để thức dậy.
