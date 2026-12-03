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
| POST | `/api/auth/register` | – | Bản test: `{ fullName, email, phone, password, confirmPassword }` → tài khoản HORSE_OWNER và JWT |
| GET | `/api/auth/me` | Bearer | Tài khoản đang đăng nhập |
| POST | `/api/auth/change-password` | Bearer | `{ currentPassword, newPassword, confirmPassword }` → JWT mới |
| POST | `/api/auth/logout` | Bearer | Huỷ token |

Luật (SRS): sai email hay sai mật khẩu báo cùng một câu; sai 5 lần khoá 5 phút; tài khoản bị vô hiệu hoá
và chủ ngựa chưa xác minh email không đăng nhập được; khi `mustChangePassword = true` chỉ gọi được
`/me`, `/change-password`, `/logout`.

Đăng ký có xác minh email vẫn dùng `/api/auth/register` khi chế độ test tắt, cùng `/verify-email` và `/resend-code`. Luồng tự đăng ký trong bản test được bật riêng bằng `app.registration.enabled=true` trong `application-local.yml` (hoặc `SELF_REGISTRATION_ENABLED=true`). Khi bật, tài khoản chủ ngựa tự đặt mật khẩu, được đăng nhập ngay và không cần xác minh email theo cấu hình bản test. Mặc định tính năng này tắt; không dùng chế độ đăng ký bỏ xác minh cho triển khai thật. API không cho người đăng ký chọn role admin/nhân viên.

## Biến môi trường

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (Base64, ≥ 256 bit), `JWT_EXPIRATION_MINUTES`,
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `PORT`, `SELF_REGISTRATION_ENABLED`.

`UPLOAD_MAX_FILE_SIZE` (mặc định `50MB`) và `UPLOAD_MAX_REQUEST_SIZE` (mặc định `51MB`) điều chỉnh `spring.servlet.multipart`. Tổng request phải lớn hơn giới hạn mỗi file để chứa dữ liệu multipart. Có thể ghi đè cùng cấu hình trong `application-local.yml` và khởi động lại backend. Trang test đọc giới hạn thực tế từ `GET /api/upload-limits` sau khi đăng nhập, không cần sửa JavaScript khi đổi mức dung lượng.

## Test

`mvn test` (dùng H2 trong bộ nhớ, không cần MySQL).

`node src/test/js/test-ui-smoke.cjs` kiểm tra luồng giao diện bằng DOM mô phỏng, gồm thêm và tự gửi yêu cầu, phân quyền, giới hạn ảnh và thử lại khi upload/gửi yêu cầu lỗi.

## Horse CRUD và Cloudinary

Dùng **JDK 21** để chạy Maven. Thiết lập `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`,
`CLOUDINARY_API_SECRET` hoặc điền mục `cloudinary` trong `application-local.yml` theo file mẫu.
Không có khóa Cloudinary vẫn chạy được CRUD; upload trả 503 cho đến khi được cấu hình.
Backend gọi Upload API có chữ ký, không đưa API secret cho frontend.

| Method | Path | Dữ liệu / kết quả |
|---|---|---|
| GET | `/api/horses` | `page=0&size=20&search=Thunder&registrationStatus=SUBMITTED`; trả PageResponse; vẫn hỗ trợ `status` cho trạng thái vòng đời |
| GET | `/api/horses/{id}` | Chi tiết ngựa |
| POST | `/api/horses` | Chủ ngựa tạo bản nháp của mình; trả 201 |
| PUT | `/api/horses/{id}` | Chủ ngựa sửa bản nháp hoặc hồ sơ bị trả lại; thay toàn bộ trường JSON |
| DELETE | `/api/horses/{id}` | Chủ ngựa xóa mềm bản nháp/bị trả lại của mình; admin giữ quyền xóa có kiểm tra vòng đời |
| POST | `/api/horses/{id}/submit` | Chủ ngựa gửi yêu cầu sau khi đã tải ảnh thành công |
| GET | `/api/horses/available-stalls` | Admin xem ô chuồng trống để nhập chuồng |
| POST | `/api/horses/{id}/approve` | Admin duyệt và nhập chuồng trong cùng giao dịch; JSON `{ "stallId": 1 }` |
| POST | `/api/horses/{id}/reject` | Admin trả lại hồ sơ, bắt buộc JSON `{ "reason": "Cần bổ sung thông tin" }` |
| PUT | `/api/horses/{id}/photo` | multipart `file`; tải mới hoặc thay ảnh |
| DELETE | `/api/horses/{id}/photo` | Xóa ảnh; trả 204 |
| GET | `/api/horses/{id}/documents` | Danh sách giấy tờ |
| POST | `/api/horses/{id}/documents` | multipart `file`, `docType`; trả 201 |
| PUT | `/api/horses/{id}/documents/{documentId}` | multipart `file`, `docType`; thay giấy tờ |
| DELETE | `/api/horses/{id}/documents/{documentId}` | Xóa giấy tờ; trả 204 |

Tất cả API yêu cầu Bearer JWT và đã đổi mật khẩu ban đầu nếu tài khoản dùng mật khẩu tạm.
Chỉ HORSE_OWNER tạo ngựa mới: chủ sở hữu lấy từ token, `external` phải là false; không được tạo ngựa cho người khác.
Admin CLUB_MANAGER xem và duyệt yêu cầu, không tự tạo hoặc sửa nội dung hồ sơ/ảnh/giấy tờ thay chủ ngựa.
Luồng yêu cầu: `DRAFT` → `SUBMITTED` → `APPROVED` hoặc `REJECTED`. Chủ ngựa chỉ sửa/xóa bản nháp hoặc hồ sơ bị trả lại, rồi gửi lại.
Khi admin duyệt, bắt buộc chọn ô chuồng AVAILABLE; backend khóa bản ghi để tránh hai ngựa cùng chiếm một ô, đặt ngựa ACTIVE, ô chuồng OCCUPIED và ghi lịch sử nhập chuồng/phân ô.
Phê duyệt trong bản test này không tạo kết quả khám sức khỏe hoặc tự phân bác sĩ/HLV.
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
Ảnh nhận JPG/PNG/WEBP; giấy tờ nhận JPG/PNG/WEBP/PDF, mặc định tối đa 50 MB mỗi file. File gốc được gửi nguyên vẹn, không tự nén hoặc đổi kích thước. Giới hạn của Cloudinary phụ thuộc gói tài khoản và có thể thấp hơn giới hạn ứng dụng; tăng cấu hình backend không thay đổi giới hạn tài khoản Cloudinary. Khi nhà cung cấp từ chối file vì dung lượng, API trả 413 kèm thông báo riêng.
`docType`: `REGISTRATION_PAPER`, `OWNERSHIP_PROOF`, `VACCINATION_BOOK`, `OTHER`.
File được kiểm tra MIME và chữ ký định dạng trước khi tải lên.
Giấy tờ dùng bảng `horse_documents`, độc lập với giấy tờ của từng lượt nhập chuồng `admission_documents`.
Hibernate `ddl-auto=update` sẽ bổ sung bảng/cột khi khởi động; môi trường quản lý schema thủ công cần áp dụng thay đổi tương ứng.

Lưu ý: URL ảnh và giấy tờ hiện dùng chế độ delivery công khai của Cloudinary; ai có URL đều có thể mở.
Chỉ dùng với giấy tờ cho phép chia sẻ qua URL. Nếu cần tài liệu riêng tư, cần cấu hình authenticated delivery trước khi đưa dữ liệu thật lên.
Khi thay/xóa file, file cũ được xóa sau khi DB commit; upload mới được dọn nếu DB rollback.
Lỗi dọn file được ghi log để xử lý lại, chưa có hàng đợi tự động retry.
Xóa mềm ngựa giữ lại file và lịch sử, không gọi xóa hàng loạt trên Cloudinary.

## Giao diện HTML kiểm thử

Chạy backend và mở `http://localhost:8080/login.html`, đăng nhập bằng tài khoản ứng dụng. Trang tự chuyển sang `/horse-test.html` để tìm kiếm, phân trang, xem chi tiết, thêm, sửa và xóa mềm hồ sơ ngựa. Tài khoản có mật khẩu tạm được yêu cầu đổi mật khẩu trước khi vào trang quản lý.

Token được giữ trong sessionStorage của tab để dùng khi chuyển trang hoặc tải lại, và được xóa khi đăng xuất. Quyền thao tác vẫn được API kiểm tra. Trên trang đăng nhập, chọn đăng ký chủ ngựa để tự tạo tài khoản cho bản test. Khi thêm ngựa mới, nút Thêm và gửi yêu cầu sẽ lưu hồ sơ, tải ảnh rồi tự gửi admin duyệt; chỉ báo thành công khi hồ sơ đã được gửi. Nếu upload hoặc gửi yêu cầu lỗi, trang giữ ID để thử lại trên cùng hồ sơ. Các bản nháp cũ hoặc hồ sơ bị trả lại vẫn có thể chỉnh sửa và gửi lại từ danh sách. Admin đăng nhập, lọc chờ duyệt và chọn ô chuồng để duyệt nhập chuồng hoặc nhập lý do trả lại. Mở trang qua backend, không mở file HTML trực tiếp.

### Swagger

Mở http://localhost:8080/swagger-ui.html. Đăng nhập qua POST /api/auth/login, sao chép accessToken và nhập vào Authorize. Nếu mustChangePassword là true, gọi POST /api/auth/change-password rồi Authorize lại bằng token mới trước khi thử API khác.

## Luồng nhập chuồng chi tiết có sẵn trên nhánh

## Flow 01 – Đăng ký chủ ngựa và nhập chuồng

Tài khoản demo (khi `SEED_DEMO_DATA=true`, mặc định bật): `vet@rtms.local`, `trainer@rtms.local`, `groom@rtms.local`,
mật khẩu `Demo@123`; kèm khu chuồng A, B (mỗi khu 5 ô) và kho thuốc. Chưa cấu hình SMTP thì mã xác minh email in ra log.

| Ai | Method | Path | Việc |
|---|---|---|---|
| Khách | POST | `/api/auth/register` | Đăng ký chủ ngựa, gửi mã 6 số |
| Khách | POST | `/api/auth/verify-email` | Xác minh email |
| Khách | POST | `/api/auth/resend-code` | Gửi lại mã (sau 60 giây, tối đa 5 lần/ngày) |
| Chủ ngựa | GET/PUT | `/api/owner/profile` | Địa chỉ, CCCD hoặc mã số thuế (bắt buộc trước khi nộp) |
| Chủ ngựa | POST | `/api/admissions` | Tạo hồ sơ ngựa (Nháp) |
| Chủ ngựa | PUT | `/api/admissions/{id}` | Sửa khi Nháp / Bị trả lại |
| Chủ ngựa | POST / DELETE | `/api/admissions/{id}/documents[/{docId}]` | Tải lên / xoá giấy tờ (PDF, JPG, PNG ≤ 10 MB) |
| Chủ ngựa | POST | `/api/admissions/{id}/submit` | Nộp hồ sơ |
| Chủ ngựa | GET | `/api/admissions/my` | Hồ sơ của tôi |
| Chung | GET | `/api/admissions/{id}`, `/api/admissions/{id}/documents/{docId}/file` | Chi tiết, xem file |
| Quản lý | GET | `/api/admissions?status=SUBMITTED&status=SCHEDULED` | Hàng chờ duyệt |
| Quản lý | POST | `/api/admissions/{id}/return` | Trả lại kèm lý do |
| Quản lý | POST | `/api/admissions/{id}/schedule` | Hẹn ngày ngựa đến |
| Quản lý | POST | `/api/admissions/{id}/papers-check` | Đối chiếu giấy tờ gốc + quét microchip |
| Quản lý | POST | `/api/admissions/{id}/admit` | Nhận ngựa, xếp ô chuồng |
| Quản lý | POST | `/api/admissions/{id}/reject` | Từ chối kèm lý do |
| Quản lý | GET | `/api/stalls/available` | Ô chuồng còn trống |
| Bác sĩ thú y | GET | `/api/admissions/exam-queue` | Ngựa chờ khám nhập chuồng |
| Bác sĩ thú y | POST | `/api/admissions/{id}/exam` | Ghi kết quả khám |
| Mọi người | GET / POST | `/api/notifications`, `/api/notifications/unread-count`, `/api/notifications/{id}/read` | Thông báo |

Trạng thái hồ sơ: Nháp → Đã nộp → (Bị trả lại → Đã nộp) → Đã hẹn ngày đến → Đã nhận vào chuồng / Bị từ chối.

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
