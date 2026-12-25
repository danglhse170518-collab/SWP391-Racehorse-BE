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

Tài khoản demo tự tạo khi `SEED_DEMO_DATA=true` (mặc định), mật khẩu `Demo@123`, không phải đổi mật khẩu:

| Email | Vai trò |
|---|---|
| `manager@rtms.local` | Quản lý câu lạc bộ |
| `trainer@rtms.local`, `trainer2@rtms.local` | Huấn luyện viên trưởng |
| `vet@rtms.local` | Bác sĩ thú y (số chứng chỉ `VET-DEMO-001`) |
| `groom@rtms.local`, `groom2@rtms.local` | Người chăm ngựa (`groom` phụ trách khu A, B) |
| `owner.demo@rtms.local` | Chủ ngựa (đã xác minh email, hồ sơ cá nhân đầy đủ) |

Trên môi trường thật nên đặt `SEED_DEMO_DATA=false` để không có tài khoản mật khẩu chung.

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
| GET | `/api/staff-accounts/{id}/handover` | Xem trước việc cần bàn giao (ô chuồng, việc chăm sóc, ngựa, giáo án đang chạy), lý do chặn, người nhận hợp lệ |
| POST | `/api/staff-accounts/{id}/deactivate` | `{ handoverToUserId }` → vô hiệu hoá và bàn giao |
| POST | `/api/staff-accounts/{id}/reactivate` | Kích hoạt lại |
| GET | `/api/staff-accounts/workload` | Tải việc của từng HLV, bác sĩ, Groom so với giới hạn 20 / 40 / 8 (`limit`, `full`); ít ngựa nhất trước = gợi ý khi nhận ngựa |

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
| POST | `/api/training-plans` | HT phụ trách | `{ horseId, templateId, startDate, endDate, goal }` → giáo án mới (201); `notes` có dòng "Cân nặng hiện tại: … kg (ngày …)" nếu ngựa có cân nặng |
| GET | `/api/training-plans?horseId&trainerId&phase&status&page&size` | CM, HT, Vet, Owner | Danh sách giáo án |
| GET | `/api/training-plans/uncovered-horses` | CM, HT | Ngựa Active + Đủ điều kiện chưa có giáo án |
| GET | `/api/training-plans/{id}` | CM, HT, Vet, Owner | Chi tiết kèm các buổi tập |
| PUT | `/api/training-plans/{id}/close` | CM, HT phụ trách | Đóng giáo án, huỷ các buổi chưa tập |
| POST | `/api/training-plans/{planId}/sessions` | HT phụ trách | Thêm buổi tập theo ca (`shift` MORNING/AFTERNOON, đặt được cả hôm nay và Chủ nhật miễn là ca chưa bắt đầu (sáng 08:00, chiều 13:00, giờ Việt Nam); Groom do BE tự lấy theo ngày tập (Groom chính hoặc người trực thay), `groomId` trong request bị bỏ qua, ngựa chưa có Groom thì `409` NO_GROOM_ASSIGNED; `409` SHIFT_HELD/SHIFT_FULL); luật BR-13/14/15, `warnings` nếu lệch giáo án mẫu hoặc trùng ca khám định kỳ (201) |
| GET | `/api/training-sessions?date=` | CM, HT, Vet, Groom | Lịch tập trong ngày (Groom chỉ thấy ngựa mình chăm) |
| GET / PUT | `/api/training-sessions/{id}` | HT phụ trách (PUT) | Xem; dời giờ/ngày hoặc sửa buổi |
| POST | `/api/training-sessions/{id}/cancel-requests` | Groom được giao | `{ reason }` Groom báo ngựa có vấn đề và xin huỷ buổi chưa bắt đầu (kể cả trong ngày tập); HT, bác sĩ phụ trách và Manager được báo. `409` CANCEL_REQUEST_EXISTS / SESSION_STARTED / SESSION_NOT_CANCELABLE |
| GET | `/api/training-session-cancel-requests?status=` | HT (ngựa mình), CM (tất cả), Groom (của mình) | Danh sách yêu cầu huỷ: `PENDING`, `APPROVED`, `REJECTED`, `EXPIRED` |
| POST | `/api/training-session-cancel-requests/{id}/approve` | HT phụ trách | `{ note? }` duyệt: huỷ buổi, kể cả đúng ngày tập miễn ca chưa bắt đầu |
| POST | `/api/training-session-cancel-requests/{id}/reject` | HT phụ trách | `{ reason }` từ chối, buổi giữ nguyên |
| POST | `/api/training-sessions/{id}/cancel` | HT phụ trách | `{ reason }` |
| POST | `/api/training-sessions/{id}/start` | HT phụ trách, Groom được giao | Chuyển sang Đang thực hiện vào ngày tập |
| POST | `/api/training-sessions/{id}/complete` | HT phụ trách, Groom được giao | Đánh dấu Đã tập (không trước ngày tập) |
| POST | `/api/training-sessions/{id}/evaluate` | HT phụ trách | `{ rating 1-5, comment, videoUrls }` trong 48 giờ sau buổi tập |
| GET | `/api/training-sessions/pending-vitals` | Vet | Buổi Vừa/Nặng đang chờ nhập chỉ số (còn trong 24h, ngựa của mình hoặc chưa có bác sĩ), kèm `deadline`. Vet cũng nhận thông báo khi buổi xong |
| POST | `/api/training-sessions/{sessionId}/vital-signs` | Vet | Nhập chỉ số sau buổi; Vừa/Nặng trong 24 giờ; vượt ngưỡng tạo cảnh báo |
| GET | `/api/threshold-alerts?horseId&handled&page&size` | CM, HT, Vet | Cảnh báo (chưa xử lý lên đầu) |
| PUT | `/api/threshold-alerts/{id}/handle` | HT, Vet | Đánh dấu đã xử lý (một lần) |
| GET | `/api/training/dashboard` | CM, HT, Vet | Lịch tập hôm nay, cảnh báo chưa xử lý, ngựa bị khoá/chấn thương/cách ly |
| GET | `/api/horses/{id}/fitness` | CM, HT, Vet, Groom, Owner | 10 buổi đã tập gần nhất kèm chỉ số và điểm, cùng cân nặng: `currentWeightKg`, `currentWeightDate`, `currentWeightSource` (`VITAL_SIGN`/`MEDICAL_EXAM`/`ADMISSION`), `weightChangeKg`, `weightChangePct` (giữa 2 lần cân mới nhất, null nếu chưa đủ) và `weightHistory` (tối đa 5 lần, mới nhất trước). Chỉ để xem, không chặn. (Groom/Owner chỉ ngựa của mình.) **Owner chỉ thấy buổi `DONE` đã được HLV lưu đánh giá (`evaluatedAt` khác null)**: danh sách buổi, sinh hiệu, cân nặng (hiện tại, lịch sử, chênh lệch tính lại trên phần được thấy, dự phòng cân nhập trại) và `openAlertCount` (chỉ cảnh báo chưa xử lý của các buổi đó) đều lọc ở BE; buổi chờ đánh giá không xuất hiện. Vai trò khác vẫn thấy đủ. |

Luật (BR-12 đến BR-18, BR-60 đến BR-62): ngựa Chấn thương/Cách ly không có giáo án; Theo dõi chỉ tập Nhẹ; bị khoá huấn luyện
không xếp buổi Vừa/Nặng; sau khi gỡ khoá giáo án kế tiếp phải bắt đầu bằng Hồi phục; cự ly 200 đến 5000 m; tối đa 2 buổi và
1 buổi Nặng mỗi ngày; hai buổi Nặng cách nhau tối thiểu 48 giờ; tải tuần (Thứ Hai đến Chủ Nhật) tăng tối đa 20% so với tuần trước;
ngựa dưới 2 tuổi không tập Nặng. Ngưỡng cảnh báo mặc định nhịp tim 220 và thân nhiệt 38,5 độ C.

Job tự động (múi giờ Asia/Ho_Chi_Minh, `TrainingJobs`): 23:59 đánh dấu Bỏ lỡ các buổi quá hạn (bù ngày cũ khi khởi động);
07:00 kiểm tra độ phủ giáo án (ngựa chưa có giáo án 3 ngày, giáo án sắp hết 3 ngày, 2 buổi Bỏ lỡ liên tiếp) và hủy buổi
Vừa/Nặng tương lai của ngựa bị khoá. Điểm trung bình 3 buổi gần nhất thấp hoặc từ 2 cảnh báo trong 7 ngày chỉ tạo thông báo
đề xuất hạ giai đoạn cho Head Trainer, không tự sửa giáo án.

Các ngưỡng đọc từ `system_settings` (có mặc định nếu thiếu): `alert.max_heart_rate_bpm`, `alert.max_temperature_c`,
`plan.missing_alert_days`, `plan.renew_reminder_days`, `session.missed_alert_count`, `load.max_weekly_increase_pct`,
`training.min_age_heavy_years`, `plan.low_rating_avg` (mới, mặc định 2,5; thêm bằng `V6__training_flow02.sql`).
Giáo án mẫu được nạp tự động khi khởi động (`TrainingTemplateSeeder`).

## Flow 03 – Khám và chăm sóc thú y

Đội frontend xem [danh sách màn hình, quyền thao tác và tiêu chí kiểm thử Luồng 3](FE_FLOW_03.md).

Mở `/horse-workflow.html` trên máy chủ backend để thử với tài khoản theo vai trò. Xem [API dành cho giao diện](API_FRONTEND.md#flow-03) và [hướng dẫn nâng cấp MySQL](database/mysql/README.md#flow-03). Để thử kê đơn, chuẩn bị thuốc đang dùng và nhập tồn vào kho thuốc trước.

1. Groom chọn ngựa ở ô chuồng mình phụ trách, mô tả tình trạng, thêm ảnh nếu có và nhấn **Gửi bác sĩ**. Từ thông báo, bác sĩ chọn **Mở báo cáo** rồi **Tiếp nhận và khám**, ghi chẩn đoán và kê thuốc nếu cần. Hệ thống lưu bệnh án, phí khám, thay đổi tồn kho và trạng thái báo cáo trong cùng một giao dịch. Groom nhận thông báo khi bác sĩ tiếp nhận và khi khám xong.
2. Bác sĩ có thể gửi lưu ý chăm sóc cho Groom mà vẫn giữ lịch tập. Nếu chọn **Khóa huấn luyện**, bác sĩ phải nhập lý do. Chấn thương nhẹ đưa ngựa vào theo dõi. Mức vừa và nặng chuyển sang chấn thương. Mức nặng tự khóa tập. Bác sĩ cũng có thể đặt khóa khẩn cấp từ hồ sơ y tế.
3. Khóa tập hủy buổi Vừa/Nặng đã lên lịch từ hôm nay, giữ lịch Nhẹ và cảnh báo buổi đang diễn ra. Chấn thương, cách ly hoặc khóa tập hủy các lượt đua còn hiệu lực chưa diễn ra. Hệ thống giữ khoản phí đã vào hóa đơn.
4. Trong **Theo dõi điều trị**, bác sĩ tái khám và xác nhận hồi phục rồi gỡ khóa. HLV xếp lại các buổi đã hủy. Giáo án tiếp theo phải bắt đầu bằng Hồi phục.
5. Khi nhận ngựa, hệ thống tạo lịch từ các ngày chăm sóc gần nhất đã biết. Bác sĩ theo dõi lịch quá hạn và ghi nhận hoàn tất trong **Chăm sóc dự phòng**. **Sức khỏe theo khu chuồng** hiển thị trạng thái từng ngựa và khóa tập.

### Lịch khám định kỳ

Trong `/horse-workflow.html`, Club Manager mở **Lịch khám định kỳ theo khu chuồng**, chọn khu, ngày áp dụng, chu kỳ tuần và ca sáng hoặc chiều cho từng ngày. Ví dụ, chọn sáng thứ Hai và chiều thứ Năm với chu kỳ 1 tuần. Mỗi ngày chọn tối đa một ca cho mỗi khu. Khu chưa cấu hình không tự lên lịch.

Hệ thống sinh lịch lúc 00:00 thứ Hai theo giờ Việt Nam và chuẩn bị trước thứ Hai kế tiếp. Trước ngày khám một ngày, tất cả bác sĩ trực đúng ca nhận thông báo trong ứng dụng nếu khu có ngựa cần khám. Bác sĩ nào trong ca cũng có thể khám. Mỗi ngựa chỉ có một kết quả theo lịch trong ngày. Nếu chưa có bác sĩ trực thì quản lý được nhắc bổ sung ca.

## Flow 04 – Sự cố chuồng trại (BR-24)

| Ai | Method | Path | Việc |
|---|---|---|---|
| Groom | POST (JSON) | `/api/incidents/condition-reports` | Cần `horseId` và `description`. Có thể thêm `incidentType`. Báo nhanh không cần ảnh |
| Thú y, Groom | GET | `/api/incidents/notifications` | Thông báo chưa đọc của người đăng nhập, mới nhất trước |
| Groom | POST (multipart) | `/api/incidents` | `horseId`, `incidentType` (OFF_FEED, COLIC_SIGNS, FEVER, HOOF_SCRATCH, LAMENESS, OTHER), `description`, `photos` (1-5 ảnh JPG/PNG, mỗi ảnh ≤ 5 MB) |
| Thú y, Quản lý, HLV, Groom | GET | `/api/incidents?status=&horseId=&urgent=` | Hộp thư sự cố: chưa xong và khẩn trước; Groom chỉ thấy ngựa mình chăm hoặc mình báo |
| Thú y, Quản lý, HLV, Groom | GET | `/api/incidents/{id}` | Chi tiết kèm ảnh |
| Thú y | POST | `/api/incidents/{id}/acknowledge` | Nhận xử lý (báo Groom) |
| Thú y | POST | `/api/incidents/{id}/close` | `{ note }` đóng sự cố (báo Groom) |

Groom gửi báo cáo trực tiếp cho ngựa trong ô mình chăm. Khi xác nhận việc được giao, kể cả việc được giao lại, Groom có thể chọn `abnormal=true` để tạo báo cáo từ ghi chú. Mỗi lần xác nhận chỉ tạo một báo cáo.

Bác sĩ phụ trách ngựa nhận thông báo trong ứng dụng. Nếu chưa có bác sĩ phụ trách đang hoạt động, hệ thống báo cho tất cả bác sĩ đang hoạt động. Nếu không có người nhận, hệ thống trả lỗi 409 và không lưu báo cáo hay xác nhận việc kèm báo cáo. Đau bụng và sốt có tiêu đề KHẨN. Ảnh lưu trên Cloudinary.

## Việc cho thuốc theo đơn (BR-21, BR-26)

Mỗi dòng thuốc trong đơn (`medicines[]` khi bác sĩ khám) nhận thêm `dosesPerDay` (1-4, mặc định 1) và `doseQuantity`
(để trống = tổng lượng chia đều cho số liều). Mỗi liều thành một việc `MEDICATION` cho Groom của ô chuồng:
giờ uống 08:00 / 08:00, 20:00 / 08:00, 14:00, 20:00 / 06:00, 12:00, 18:00, 22:00. Các liều còn lại của hôm nay
được tạo ngay khi kê đơn, các ngày sau do job 00:05 tạo cho tới hết `durationDays`. Thuốc trừ kho và tính chi phí
lúc kê đơn, nên khi Groom xác nhận đã cho thuốc thì không trừ kho lần nữa.

## Vật tư dùng chung theo khu (BR-42)

| Ai | Method | Path | Việc |
|---|---|---|---|
| Groom (khu mình), Quản lý | POST | `/api/supplies/shared-usage` | `{ supplyId, areaId, quantity, note? }` ghi vật tư loại Dụng cụ dùng cho cả khu (chất độn, sát trùng...); trừ kho của khu |
| Quản lý | POST | `/api/supplies/shared-usage/allocate?month=2026-11` | Chia chi phí của tháng (job tự chạy 05:30 ngày 1 cho tháng trước) |

Cuối tháng, tổng chi phí vật tư dùng chung của mỗi khu được chia đều cho các ngựa ở khu trong tháng (theo lịch sử vào/ra
ô chuồng), ghi thành chi phí loại "Vật tư dùng chung" của từng ngựa; số lẻ cộng vào ngựa đầu tiên. Chạy lại không ghi trùng.

## Ngựa rời trung tâm (BR-10)

Khi chủ ngựa muốn rút ngựa, gửi `POST /api/horses/{id}/withdrawal-requests` trước ít nhất 30 ngày.
Không chọn ngày thì hệ thống lấy ngày gửi theo giờ Việt Nam cộng 30 ngày. Manager nhận thông báo khi chủ ngựa gửi
hoặc hủy yêu cầu. Xem [API rút ngựa](API_FRONTEND.md#rút-ngựa-khỏi-clb-br-10). Với loại `WITHDRAWN`, Manager
chỉ ghi nhận bàn giao khi có yêu cầu đang chờ và ngày rời không sớm hơn ngày rút đã chọn.
Ngựa vẫn được chăm sóc và giữ ô chuồng đến lúc bàn giao. Không tự động xuất chuồng khi đến hạn.
Nếu quản lý lược đồ bằng SQL, dùng `database/mysql/V29__horse_withdrawal_requests.sql`.

`POST /api/horses/{id}/departure` (Club Manager): `{ type: RETIRED | SOLD | WITHDRAWN | DECEASED, departureDate, note? }`.
Chỉ cho ngựa đang ở trung tâm; ngày rời không ở tương lai và không trước ngày nhập chuồng. Hệ thống giải phóng ô chuồng
(ghi giờ ra khỏi ô), huỷ buổi tập và việc chăm sóc chưa làm từ ngày rời, huỷ lượt đăng ký đua sắp tới (xoá phí chưa vào
hoá đơn), đóng giáo án, khẩu phần và lịch chăm sóc phòng ngừa; báo chủ ngựa, HLV, bác sĩ, Groom. Lịch sử được giữ;
ngựa đã rời không hoạt động lại (quay lại phải làm hồ sơ nhập chuồng mới). Ngừng tính phí và hoá đơn cuối làm ở Flow 06
dựa vào `horses.departed_at`.

## Gói dịch vụ (Cơ bản / Nâng cao)

| Gói | Gồm | Phí mặc định / tháng |
|---|---|---|
| `BASIC` Cơ bản | Ô chuồng, chăm sóc, huấn luyện tối đa 3 buổi/tuần, **không** đăng ký đua | 60.000 đ |
| `ADVANCED` Nâng cao | Ô chuồng, chăm sóc, huấn luyện đầy đủ theo giáo án, đăng ký đua | 100.000 đ |

Trọn gói: chủ ngựa chỉ trả phí gói và phí đăng ký đua; thức ăn, thuốc, phí khám, vật tư dùng chung vẫn được ghi để
theo dõi chi phí nội bộ (`CostCategory.billedUnderPackage()`). Giá và số buổi lấy từ `system_settings`
(`fee.package.basic_monthly_vnd`, `fee.package.advanced_monthly_vnd`, `package.basic.max_sessions_per_week`).

- Chủ ngựa chọn gói khi tạo hồ sơ (`servicePackage` trong `POST /api/admissions`, mặc định `BASIC`).
- Club Manager đổi gói: `PUT /api/horses/{id}/service-package` `{ servicePackage }`.
- Phí gói mỗi tháng tính theo số ngày ngựa ở trung tâm (từ ngày nhập chuồng tới ngày rời): job 05:45 ngày 1,
  hoặc `POST /api/package-fees/charge?month=2026-11`; chạy lại không ghi trùng. Ngựa nhận trước khi có gói = Nâng cao.

## Thanh toán phí gói qua PayOS

| Ai | Method | Path | Việc |
|---|---|---|---|
| Chủ ngựa | GET | `/api/package-payments/my` | Các khoản phí gói tháng của tôi: số tiền, đã trả chưa, mã QR đang chờ |
| Chủ ngựa | POST | `/api/package-payments/fees/{costEntryId}` | Tạo mã QR PayOS (hạn 30 phút; còn hạn thì trả lại mã cũ). Trả về `checkoutUrl`, `qrCode` |
| Chủ ngựa, Quản lý | POST | `/api/package-payments/{orderCode}/sync` | Hỏi lại PayOS trạng thái lệnh (khi webhook chưa tới) |
| Quản lý | GET | `/api/package-payments?month=2026-11` | Phí gói của tháng và ai đã trả |
| PayOS | POST | `/api/package-payments/payos/webhook` | PayOS báo đã nhận tiền; kiểm tra chữ ký bằng checksum key |

Phí gói được ghi lúc 05:45 ngày 1 cho tháng trước. Trả xong thì báo (và email) chủ ngựa, báo Club Manager.
Biến môi trường: `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY` (lấy ở my.payos.vn), `FRONTEND_URL` cho trang quay về.
Trong my.payos.vn, đặt Webhook URL là `https://<backend>/api/package-payments/payos/webhook`.

### Đối soát phí gói

- Khi tạo QR tháng đầu hoặc phí tháng, BE dùng dòng hóa đơn đã gắn với `cost_entries.invoice_line_id`.
  Nếu chưa có dòng này, BE phát hành hóa đơn riêng cho khoản phí, tạo dòng `TRAINING` và lưu liên kết.
  Hạn tháng đầu lấy từ hồ sơ ngựa. Các tháng khác áp dụng `invoice.due_days` kể từ ngày phát hành.
- `payment_orders` lưu lệnh và liên kết tới hóa đơn. `package_payments` giữ thông tin QR và khoản phí
  cho các API hiện có. Hai bảng dùng chung `order_code`. Tạo lại QR cùng khoản phí dùng lại hóa đơn.
- Webhook hợp lệ hoặc thao tác kiểm tra với PayOS xác nhận đúng số tiền sẽ tạo một khoản thu
  `payments.method = 'PAYOS'`, gắn `payment_orders.payment_id` và cộng vào `invoices.paid_amount`
  trong cùng giao dịch. Trạng thái hóa đơn là `PARTLY_PAID` nếu còn dư nợ, `PAID` khi đã thu đủ.
  Việc trình duyệt quay về trang thanh toán không tự xác nhận đã nhận tiền.
- Nếu số tiền không khớp, đơn đã bị hủy hoặc một mã khác đã trả cùng khoản phí, kiểm tra log
  `requires reconciliation` và đối soát trên PayOS trước khi xử lý. Hệ thống không tự cộng thêm tiền.
- Các lệnh cũ đang chờ được liên kết khi dùng lại QR hoặc xác nhận qua PayOS. Bản cập nhật không tự
  ghi bù các giao dịch đã thanh toán trước đó.

Tra cứu một mã PayOS bằng cách truyền mã đơn vào tham số `?`.

```sql
SELECT o.order_code, o.status AS order_status, o.amount, o.payment_id,
       p.method, p.paid_at, i.invoice_no, i.total_amount, i.paid_amount, i.status AS invoice_status
FROM payment_orders o
JOIN invoices i ON i.id = o.invoice_id
LEFT JOIN payments p ON p.id = o.payment_id AND p.invoice_id = i.id
WHERE o.order_code = ?;
```

## Biến môi trường

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (Base64, ≥ 256 bit), `JWT_EXPIRATION_MINUTES`,
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_PHONE` (10 số, mặc định `0900000000`), `SEED_DEMO_DATA`, `PORT`,
`CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` (lưu ảnh và tệp).

## Test

`mvn test` (dùng H2 trong bộ nhớ, không cần MySQL).

## Deploy (Render Free + TiDB Cloud Starter, giống EXE101)

Đang chạy: https://swp391-racehorse-be.onrender.com/swagger-ui/index.html

1. **Database (TiDB Cloud Starter, miễn phí, tương thích MySQL):** tạo instance ở AWS Singapore, mở *Connect* để lấy Host / User và bấm *Generate Password*.
   Nạp V1 → V2 → V3 vào database `rtms` (database đã có từ trước thì chạy thêm các migration mới theo thứ tự (V4, V5, V6): `-Files V4__extend_horse_registration.sql,V5__horse_admission_compatibility.sql,V6__training_flow02.sql`, chạy lại nhiều lần vẫn an toàn) (script hỏi mật khẩu trong terminal, không lưu lại):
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
| `FRONTEND_URL` | Domain FE (ví dụ `https://...up.railway.app`) để gắn link "Xem chi tiết" vào email thông báo (BR-32); để trống thì email không có link |
| `MAILJET_API_KEY`, `MAILJET_SECRET_KEY` | Gửi email qua Mailjet HTTP API (ưu tiên trước Brevo); `MAIL_FROM` phải là sender đã xác minh trong Mailjet |
| `BREVO_API_KEY` | API key Brevo để gửi email qua HTTP (Render Free chặn cổng SMTP); có key thì không dùng SMTP |
| `MAIL_FROM` | email người gửi, phải là sender đã xác minh trong Brevo |
| `MAIL_FROM_NAME` | tên người gửi, mặc định `RTMS` |
| `DDL_AUTO` | `update` (giống EXE101: Hibernate tự thêm bảng/cột mới; xem CONTRIBUTING 6a) |
| `SEED_DEMO_DATA` | `false` khi chạy thật |

Render tự đặt `PORT`. Sau khi deploy: `https://<tên-service>.onrender.com/swagger-ui.html`.
Gói Free của Render ngủ sau 15 phút không có request, lần gọi đầu mất ~1 phút để thức dậy.

## Horse CRUD và Cloudinary

Dùng **JDK 21** để chạy Maven. Thiết lập `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`,
`CLOUDINARY_API_SECRET` hoặc điền mục `cloudinary` trong `application-local.yml` theo file mẫu.
Không có khóa Cloudinary vẫn chạy được CRUD; upload trả 503 cho đến khi được cấu hình.
Backend gọi Upload API có chữ ký, không đưa API secret cho frontend.

| Method | Path | Dữ liệu / kết quả |
|---|---|---|
| GET | `/api/horses` | `page=0&size=20&search=Thunder&registrationStatus=SUBMITTED`; trả PageResponse; lọc theo `status` (vòng đời) và `healthStatus` (sức khỏe) |
| GET | `/api/horses/{id}` | Chi tiết ngựa, chủ sở hữu, khu/ô chuồng, phả hệ và cờ khóa huấn luyện |
| GET | `/api/horses/{id}/medical-history` | Lịch sử bệnh án phân trang. Thêm `weightsOnly=true` để chỉ lấy các lần có cân nặng |
| POST | `/api/horses` | Chủ ngựa tạo bản nháp của mình. Quản lý tạo bản nháp cho chủ ngựa qua `ownerId`. Trả 201. |
| PUT | `/api/horses/{id}` | Chủ ngựa hoặc quản lý sửa bản nháp hoặc hồ sơ bị từ chối. Dữ liệu được cập nhật theo body. |
| DELETE | `/api/horses/{id}` | Chủ ngựa xóa mềm bản nháp/bị trả lại của mình; admin giữ quyền xóa có kiểm tra vòng đời |
| POST | `/api/horses/{id}/submit` | Chủ ngựa gửi yêu cầu khi có hồ sơ cá nhân đầy đủ, ảnh và ít nhất một giấy tờ |
| GET | `/api/horses/available-stalls` | Admin xem ô chuồng trống để nhập chuồng |
| POST | `/api/horses/{id}/refer-to-vet` | Gửi {arrivalDate, stallId?, skipReason?} để hẹn và giữ ô. Bỏ stallId để tự chọn ô hoặc vào hàng chờ khi hết chỗ. |
| POST | `/api/horses/{id}/approve` | Gửi {stallId?, trainerId?, vetId?}. Mặc định dùng ô đã giữ và tự phân công. |
| POST | `/api/horses/{id}/reject` | Admin trả lại hồ sơ, bắt buộc JSON `{ "reason": "Cần bổ sung thông tin" }` |
| PUT | `/api/horses/{id}/photo` | multipart `file`; tải mới hoặc thay ảnh |
| DELETE | `/api/horses/{id}/photo` | Xóa ảnh; trả 204 |
| GET | `/api/horses/{id}/documents` | Danh sách giấy tờ |
| POST | `/api/horses/{id}/documents` | multipart `file`, `docType`; trả 201 |
| PUT | `/api/horses/{id}/documents/{documentId}` | multipart `file`, `docType`; thay giấy tờ |
| DELETE | `/api/horses/{id}/documents/{documentId}` | Xóa giấy tờ; trả 204 |

Tất cả API yêu cầu Bearer JWT và đã đổi mật khẩu ban đầu nếu tài khoản dùng mật khẩu tạm.
Chủ ngựa lấy chủ sở hữu từ token. Quản lý tạo hồ sơ cho chủ ngựa đang hoạt động bằng `ownerId`. `external` phải là `false` với hồ sơ mới trên API này.
Quản lý có thể sửa hồ sơ nháp hoặc hồ sơ bị từ chối trước khi nhập chuồng. Nếu bỏ `ownerId` khi sửa, hệ thống giữ chủ hiện tại. Việc nộp hồ sơ và ghi ảnh/giấy tờ vẫn do chủ ngựa thực hiện.
Luồng yêu cầu: `DRAFT` → `SUBMITTED` → `APPROVED` hoặc `REJECTED`. Chủ ngựa chỉ sửa/xóa bản nháp hoặc hồ sơ bị trả lại, rồi gửi lại.
Quản lý duyệt hồ sơ đã nộp trước khi hẹn khám. Từ ngày hẹn, khi ngựa đến, quản lý đối chiếu giấy tờ gốc rồi xác nhận khớp để chuyển hồ sơ cho bác sĩ. Chỉ khi bác sĩ kết luận `approvedForAdmission=true` thì quản lý mới có thể nhận ngựa vào chuồng.
Hồ sơ cũ chưa có trạng thái duyệt được hiển thị APPROVED và không tự chuyển ô chuồng hay tự tạo lịch sử nhập chuồng.
Mã `HR-0001` tự sinh. Ngựa mới ở trạng thái vòng đời PENDING_ADMISSION cho đến khi được duyệt nhập chuồng.
Không xóa ngựa đang ACTIVE, có chuồng, hoặc đang là bố/mẹ trong phả hệ.

```json
{
  "name": "Thunder",
  "sex": "MALE",
  "birthDate": "2020-05-15",
  "color": "Brown",
  "microchipId": "123456789012345",
  "registrationNo": "REG-001",
  "external": false,
  "weightKg": 450.5,
  "declaredMedicalHistory": "Lịch sử y tế do chủ ngựa khai báo"
}
```

`breed`, `sireId`, `damId` là tùy chọn; các giá trị enum xem Swagger.
Tạo hồ sơ trước, sau đó upload ảnh/giấy tờ bằng ID trả về. Bắt buộc có ảnh lưu thành công trước khi gửi yêu cầu; upload lỗi vẫn giữ bản nháp để chủ ngựa thử lại.
Ảnh nhận JPG/PNG/WEBP. Mặc định ứng dụng không đặt giới hạn dung lượng ảnh. Có thể đặt giới hạn triển khai qua `UPLOAD_MAX_FILE_SIZE` và `UPLOAD_MAX_REQUEST_SIZE`. Giấy tờ ngựa nhận JPG/PNG/WEBP/PDF, tối đa 50 MB mỗi file. Backend chuyển tiếp file gốc sang Cloudinary. Khi Cloudinary từ chối vì vượt giới hạn tài khoản, API trả `413` kèm thông báo riêng.
`docType`: `REGISTRATION_PAPER`, `OWNERSHIP_PROOF`, `VACCINATION_BOOK`, `OTHER`.
File được kiểm tra MIME và chữ ký định dạng trước khi tải lên.
Giấy tờ dùng bảng `horse_documents`, độc lập với giấy tờ của từng lượt nhập chuồng `admission_documents`.
Hibernate `ddl-auto=update` sẽ bổ sung bảng/cột khi khởi động; môi trường quản lý schema thủ công cần áp dụng thay đổi tương ứng.

Lưu ý: URL ảnh và giấy tờ hiện dùng chế độ delivery công khai của Cloudinary; ai có URL đều có thể mở.
Chỉ dùng với giấy tờ cho phép chia sẻ qua URL. Nếu cần tài liệu riêng tư, cần cấu hình authenticated delivery trước khi đưa dữ liệu thật lên.
Khi thay/xóa file, file cũ được xóa sau khi DB commit; upload mới được dọn nếu DB rollback.
Lỗi dọn file được ghi log để xử lý lại, chưa có hàng đợi tự động retry.
Xóa mềm ngựa giữ lại file và lịch sử, không gọi xóa hàng loạt trên Cloudinary.

## Flow 01 – Đăng ký chủ ngựa và nhập chuồng

Tài khoản demo (khi `SEED_DEMO_DATA=true`, mặc định bật): `vet@rtms.local`, `trainer@rtms.local`, `groom@rtms.local`,
mật khẩu `Demo@123`; kèm khu chuồng A, B (mỗi khu 5 ô) và kho thuốc. Chưa cấu hình SMTP thì mã xác minh email in ra log.

Chủ ngựa đăng ký xong chưa đăng nhập được (403) cho tới khi nhập mã 6 số gửi qua email (hết hạn sau 24 giờ,
sai tối đa 5 lần). Trên Render đặt `BREVO_API_KEY` và `MAIL_FROM` (Render Free chặn cổng SMTP nên Gmail SMTP không gửi được);
máy cá nhân có thể dùng `MAIL_HOST`... (SMTP, timeout 10 giây). Không đặt gì thì mã chỉ nằm trong log của server.

| Ai | Method | Path | Việc |
|---|---|---|---|
| Khách | POST | `/api/auth/register` | Đăng ký chủ ngựa, gửi mã 6 số (không trả token) |
| Khách | POST | `/api/auth/verify-email` | Xác minh email |
| Khách | POST | `/api/auth/resend-code` | Gửi lại mã (sau 60 giây, tối đa 5 lần/ngày) |
| Khách | POST | `/api/auth/forgot-password` | Quên mật khẩu bước 1: gửi mã 6 số (luôn trả cùng một câu) |
| Khách | POST | `/api/auth/verify-reset-code` | Bước 2: kiểm tra mã (hiệu lực 30 phút, sai tối đa 5 lần) |
| Khách | POST | `/api/auth/reset-password` | Bước 3: mật khẩu mới; mở khoá đăng nhập, đăng xuất mọi phiên cũ |
| Chủ ngựa | GET/PUT | `/api/owner/profile` | Địa chỉ, CCCD hoặc mã số thuế (bắt buộc trước khi nộp) |
| Chủ ngựa | POST | `/api/admissions` | Tạo hồ sơ ngựa (Nháp): tên, ngày sinh, giới tính, màu, microchip, số đăng ký, bố, mẹ, `breed`, `declaredMedicalHistory`, `previousRaces[]` (giải, ngày, trường đua, cự ly, hạng, tiền thưởng) |
| Chủ ngựa | PUT | `/api/admissions/{id}` | Sửa khi Nháp / Bị trả lại |
| Chủ ngựa | POST / DELETE | `/api/admissions/{id}/documents[/{docId}]` | Tải lên / xoá giấy tờ (PDF, JPG, PNG ≤ 10 MB), lưu trên Cloudinary |
| Chủ ngựa | POST | `/api/admissions/{id}/submit` | Nộp hồ sơ (cần ảnh ngựa qua `PUT /api/horses/{horseId}/photo`, ít nhất một giấy tờ và hồ sơ cá nhân đầy đủ) |
| Chủ ngựa | GET | `/api/admissions/my` | Hồ sơ của tôi (hồ sơ đang chờ có `queue.position`, lý do chờ) |
| Chủ ngựa | POST | `/api/admissions/{id}/cancel` | Hủy hồ sơ nháp hoặc bị trả lại (lý do tùy chọn) |
| Chung | GET | `/api/admissions/{id}`, `/api/admissions/{id}/documents/{docId}/file` | Chi tiết, xem file |
| Quản lý | GET | `/api/admissions?status=SUBMITTED&status=SCHEDULED` | Hàng chờ duyệt |
| Quản lý | POST | `/api/admissions/{id}/approve-dossier` | Duyệt hồ sơ đã đọc. Hồ sơ vẫn ở trạng thái `SUBMITTED` với `dossierApproved=true` và `papersChecked=false` |
| Quản lý | POST | `/api/admissions/{id}/return` | Trả lại kèm lý do. Chủ ngựa nộp lại thì quản lý phải duyệt lại |
| Quản lý | POST | `/api/admissions/{id}/wait` | Đưa hồ sơ đã duyệt vào hàng chờ với `queueReason` là `NO_STALL` hoặc `NO_STAFF` (BR-56) |
| Quản lý | GET | `/api/admissions/waiting` | Hàng chờ theo thứ tự vào hàng |
| Quản lý | POST | `/api/admissions/{id}/schedule` | `{ arrivalDate, shiftType, vetId?, stallId?, skipReason? }` hẹn khám sau khi duyệt hồ sơ. Hệ thống tự chọn ô nếu bỏ trống và đưa vào hàng chờ nếu hết ô. Cần `skipReason` nếu bỏ qua hồ sơ chờ trước |
| Quản lý | POST | `/api/admissions/{id}/reschedule` | Ngựa không đến đúng hẹn: hẹn ngày khác |
| Quản lý | POST | `/api/admissions/{id}/cancel` | `{ reason }` huỷ hồ sơ (ngựa không đến), bắt buộc lý do |
| Quản lý | POST | `/api/admissions/{id}/papers-check` | Từ ngày hẹn, gửi `{ "papersMatch": true }` sau khi đối chiếu bản gốc để chuyển cho bác sĩ. Có thể gửi thêm `scannedMicrochipId` |
| Quản lý | POST | `/api/admissions/{id}/admit` | `{ stallId?, trainerId?, vetId? }` nhận ngựa vào ô đã giữ (hoặc ô khác), xếp ô chuồng, gán HLV và bác sĩ phụ trách (để trống = người đang phụ trách ít ngựa nhất, BR-57) |
| Quản lý | PUT | `/api/horses/{id}/responsible-staff` | `{ trainerId?, vetId? }` đổi HLV / bác sĩ phụ trách; giáo án đang chạy đi theo HLV mới |
| Quản lý | POST | `/api/admissions/{id}/reject` | Từ chối kèm lý do |
| Quản lý | GET | `/api/stalls/available` | Ô chuồng còn trống |
| Bác sĩ thú y | GET | `/api/admissions/exam-queue` | Ngựa chờ khám nhập chuồng |
| Bác sĩ thú y | POST | `/api/admissions/{id}/exam` | Ghi kết quả khám |
| Mọi người | GET / POST | `/api/notifications`, `/api/notifications/unread-count`, `/api/notifications/{id}/read` | Thông báo |

Luồng tiếp nhận đi từ nháp → đã nộp → đã duyệt hồ sơ → đã hẹn khám → đã duyệt giấy tờ gốc → bác sĩ khám → nhận vào chuồng hoặc từ chối.

**Trình tự nhập chuồng từ hồ sơ ngựa**

1. Quản lý đọc hồ sơ rồi gọi `POST /api/admissions/{admissionId}/approve-dossier`. Nếu chỉ có mã ngựa, dùng `POST /api/horses/{id}/approve-dossier`. Xem kết quả qua `GET /api/horses/{id}/review`.
2. Quản lý đặt hẹn bằng `POST /api/admissions/{admissionId}/schedule` hoặc `POST /api/horses/{id}/refer-to-vet`. Bước này giữ ô chuồng, phân công bác sĩ theo lịch trực và thông báo cho chủ ngựa. Nếu hết ô tự chọn, hồ sơ chuyển sang `WAITING_STALL`.
3. Từ ngày hẹn theo giờ Việt Nam, quản lý đối chiếu giấy tờ gốc khi ngựa đến rồi gọi `POST /api/admissions/{admissionId}/papers-check`. Chỉ khi giấy tờ khớp thì bác sĩ mới nhận thông báo và thấy hồ sơ trong hàng chờ khám.
4. Sau khi bác sĩ xác nhận đủ điều kiện, quản lý nhận ngựa và phân công. Nếu thiếu người, quản lý đưa hồ sơ vào hàng chờ NO_STAFF, giữ kết quả khám và ô đã đặt để nhận sau.

## Dữ liệu mẫu

File [`db/sample-data.sql`](db/sample-data.sql) tạo sẵn dữ liệu Flow 01 để chạy thử và demo. Chạy lại nhiều lần được:
mỗi lần chạy sẽ xoá dữ liệu mẫu cũ rồi tạo lại, không đụng tới dữ liệu khác.

1. Chạy app một lần để tạo bảng và tài khoản demo.
2. Nạp dữ liệu:
   ```
   mysql -u root -p --default-character-set=utf8mb4 rtms < db/sample-data.sql
   ```
3. Tạo 2 file giấy tờ mẫu `uploads/sample/giay-dang-ky.png` và `uploads/sample/so-tiem-phong.pdf`
   (file bất kỳ, chỉ để API xem file trả về được).

Tài khoản (mật khẩu `Demo@123`):

| Email | Vai trò | Ghi chú |
|---|---|---|
| `manager@sample.rtms.vn` | Quản lý | Không phải đổi mật khẩu |
| `vet@rtms.local` | Bác sĩ thú y | Tài khoản demo của app |
| `owner.an@sample.rtms.vn` | Chủ ngựa | 4 hồ sơ: 2 đã nhận, 1 đã nộp, 1 bị từ chối |
| `owner.binh@sample.rtms.vn` | Chủ ngựa | 3 hồ sơ: 1 đã nhận, 1 hẹn đến hôm nay, 1 bị trả lại |
| `owner.cuong@sample.rtms.vn` | Chủ ngựa | 1 bản nháp, chưa điền hồ sơ cá nhân |
| `owner.dung@sample.rtms.vn` | Chủ ngựa | Chưa xác minh email, mã `123456` |
