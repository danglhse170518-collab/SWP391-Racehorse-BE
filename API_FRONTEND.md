# Tài liệu API cho Frontend (RTMS Backend)

**Luồng 3** · [Danh sách màn hình và thao tác FE cần bổ sung theo vai trò](FE_FLOW_03.md) · [API khám, điều trị và dự phòng](#flow-03)

## 1. Thông tin kết nối chung

- **Base URL:** `http://localhost:8080`
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`
- **CORS mặc định:** `http://localhost:5173`, `http://localhost:3000` (cấu hình qua `app.cors.allowed-origins` / biến môi trường `CORS_ORIGINS`)
  - Methods: `GET, POST, PUT, PATCH, DELETE, OPTIONS`
  - Headers: `Authorization, Content-Type`
- **Xác thực JWT:**
  - Truyền header: `Authorization: Bearer <accessToken>`
  - Thời hạn token mặc định: `1440` phút (24 giờ cố định, không gia hạn theo hoạt động) (`app.jwt.expiration-minutes`)
- **Format phân trang (`PageResponse<T>`):** `page` bắt đầu từ `0`
  ```json
  {
    "items": [],
    "page": 0,
    "size": 20,
    "totalItems": 0,
    "totalPages": 0
  }
  ```
- **Format lỗi (`ErrorResponse`):** (`errors` chỉ xuất hiện khi có lỗi validation từng field)
  ```json
  {
    "status": 400,
    "message": "Thông báo lỗi tiếng Việt",
    "errors": {
      "fieldName": "Chi tiết lỗi của field"
    },
    "timestamp": "2026-12-03T21:30:00"
  }
  ```

### Tài khoản seed mặc định (môi trường dev)

| Role | Email | Mật khẩu | Lưu ý |
|---|---|---|---|
| `CLUB_MANAGER` | `admin@rtms.local` | `Admin@123` | Lần đăng nhập đầu có `mustChangePassword = true`, cần đổi mật khẩu qua `/api/auth/change-password` |
| `VETERINARIAN` | `vet@rtms.local` | `Demo@123` | Tạo khi `app.seed.demo-data=true` |
| `HEAD_TRAINER` | `trainer@rtms.local` | `Demo@123` | Tạo khi `app.seed.demo-data=true` |
| `GROOM` | `groom@rtms.local` | `Demo@123` | Tạo khi `app.seed.demo-data=true` |

---

## 2. Auth & Đăng ký chủ ngựa (`/api/auth`)

### `POST /api/auth/login` (Public)
Đăng nhập bằng email và mật khẩu.

- **Request body:**
  ```json
  {
    "email": "admin@rtms.local",
    "password": "Admin@123"
  }
  ```
- **Response `200 OK` (`LoginResponse`):**
  ```json
  {
    "accessToken": "eyJhbGciOi...",
    "tokenType": "Bearer",
    "expiresAt": "2026-12-03T22:30:00Z",
    "mustChangePassword": true,
    "user": {
      "id": 1,
      "fullName": "Club Manager",
      "email": "admin@rtms.local",
      "phone": null,
      "avatarUrl": null,
      "role": "CLUB_MANAGER",
      "roleName": "Quản lý câu lạc bộ",
      "permissions": [],
      "mustChangePassword": true
    }
  }
  ```
  > Nếu `mustChangePassword === true`, Frontend cần điều hướng user sang màn hình đổi mật khẩu trước khi vào ứng dụng.

### `POST /api/auth/register` (Public)
Đăng ký tài khoản chủ ngựa (`HORSE_OWNER`).

- **Request body (`RegisterOwnerRequest`):**
  ```json
  {
    "fullName": "Nguyễn Văn A",
    "email": "owner@example.com",
    "phone": "0901234567",
    "password": "Password@123",
    "confirmPassword": "Password@123"
  }
  ```
  - `password`: 8–72 ký tự.
- **Response `201 Created`:**
  - Nếu `app.registration.enabled = true` (đang bật trong `application-local.yml`): trả về `LoginResponse` (đăng nhập ngay không cần xác minh email).
  - Nếu `app.registration.enabled = false` (mặc định): trả về `MessageResponse`:
    ```json
    {
      "message": "Đăng ký thành công. Vui lòng nhập mã xác minh đã gửi tới email của bạn."
    }
    ```

### `POST /api/auth/verify-email` (Public)
Xác minh email bằng mã 6 chữ số (khi `app.registration.enabled = false`).

- **Request body:**
  ```json
  {
    "email": "owner@example.com",
    "code": "123456"
  }
  ```
- **Response `200 OK`:**
  ```json
  {
    "message": "Xác minh email thành công. Bạn có thể đăng nhập."
  }
  ```

### `POST /api/auth/resend-code` (Public)
Gửi lại mã xác minh (cooldown 60 giây, tối đa 5 lần/ngày).

- **Request body:**
  ```json
  {
    "email": "owner@example.com"
  }
  ```
- **Response `200 OK`:**
  ```json
  {
    "message": "Đã gửi mã xác minh mới tới email của bạn."
  }
  ```

### `GET /api/auth/me` (Authenticated)
Lấy thông tin tài khoản đang đăng nhập (`UserInfo`).

### `POST /api/auth/change-password` (Authenticated)
Đổi mật khẩu và nhận JWT mới.

- **Request body:**
  ```json
  {
    "currentPassword": "Admin@123",
    "newPassword": "NewPassword@123",
    "confirmPassword": "NewPassword@123"
  }
  ```
- **Response `200 OK`:** `LoginResponse` (với `accessToken` mới và `mustChangePassword = false`).

### `POST /api/auth/logout` (Authenticated)
Huỷ token hiện tại.

- **Response `200 OK`:**
  ```json
  {
    "message": "Đăng xuất thành công."
  }
  ```

---

## 3. Hồ sơ chủ ngựa (`/api/owner/profile`)

> Yêu cầu role `HORSE_OWNER`. Chủ ngựa cần hoàn tất hồ sơ (`complete: true`) trước khi nộp hồ sơ ngựa đầu tiên.

### `GET /api/owner/profile`
- **Response `200 OK` (`OwnerProfileResponse`):**
  ```json
  {
    "fullName": "Nguyễn Văn A",
    "email": "owner@example.com",
    "phone": "0901234567",
    "address": "123 Đường ABC, TP.HCM",
    "citizenId": "079099001234",
    "taxCode": null,
    "complete": true
  }
  ```

### `PUT /api/owner/profile`
- **Request body (`OwnerProfileRequest`):**
  - `address`: bắt buộc, tối đa 255 ký tự.
  - `citizenId`: rỗng hoặc đúng 12 chữ số (`^[0-9]{12}$`).
  - `taxCode`: rỗng hoặc 10 chữ số / `10 số-3 số` (`^[0-9]{10}(-[0-9]{3})?$`).
  - Cần có ít nhất `citizenId` hoặc `taxCode`.
  ```json
  {
    "address": "123 Đường ABC, TP.HCM",
    "citizenId": "079099001234",
    "taxCode": ""
  }
  ```
- **Response `200 OK`:** `OwnerProfileResponse`

---

## 4. Hồ sơ nhập chuồng — Flow 01 (`/api/admissions`)

### Quản lý nội dung cam kết

- `GET /api/admissions/commitment` dành cho `CLUB_MANAGER` và `HORSE_OWNER`. Ban đầu API trả [bản mẫu 1.0](CAM_KET_NHAP_CHUONG.md). Luôn lấy phiên bản từ API.
- `PUT /api/admissions/commitment` chỉ dành cho `CLUB_MANAGER`. Gửi lại `version` đã đọc, `title` (tối đa 255 ký tự) và **toàn bộ** `rows` theo thứ tự muốn hiển thị. Có thể thêm, sửa, xóa hoặc đổi thứ tự các dòng. Cần 1–30 dòng. Mỗi dòng phải có `topic` (tối đa 100 ký tự), `owner` và `club` (tối đa 2.000 ký tự mỗi bên). Hiển thị các trường dưới dạng văn bản thuần. Nhãn nút do hệ thống quản lý.
- Khi nội dung thay đổi, API trả 200 kèm bản mới có hiệu lực ngay. Nếu bản đang sửa đã cũ, API trả 409. Tải lại nội dung trước khi sửa tiếp. Không tự động ghi đè.
- `GET /api/admissions/{id}/commitment` trả nội dung của lần xác nhận gần nhất, kể cả khi mẫu chung đã thay đổi. Chỉ chủ ngựa có quyền xem hồ sơ và Manager được xem theo quyền truy cập hồ sơ. Trả 404 nếu chưa có xác nhận hoặc không tìm thấy hồ sơ trong phạm vi được xem.

Ví dụ cấu trúc yêu cầu PUT rút gọn, khi lưu thực tế hãy gửi đủ tất cả các dòng cần giữ.

```json
{
  "version": "1.0",
  "title": "Cam kết tiếp nhận và chăm sóc ngựa",
  "rows": [
    {
      "topic": "Khám và nhập chuồng",
      "owner": "Tôi đưa ngựa đến đúng lịch và mang giấy tờ để đối chiếu.",
      "club": "CLB tổ chức khám và thông báo kết quả tiếp nhận."
    }
  ]
}
```

### Cam kết trước khi nộp từng hồ sơ ngựa

1. Sau khi chủ ngựa điền xong hồ sơ và tải ảnh, giấy tờ, gọi `GET /api/admissions/commitment`. Không gọi khi chỉ lưu nháp hoặc cập nhật hồ sơ cá nhân.
2. Hiển thị `title` cùng tên ngựa đang đăng ký. Dùng `rows` để dựng bảng ba cột **Nội dung** (`topic`), **Chủ ngựa** (`owner`) và **Câu lạc bộ** (`club`). Chỉ có một nút dùng `buttonLabel` **Đã đọc và xác nhận**. Không thêm checkbox hoặc nút nộp thứ hai.
3. Chỉ khi chủ ngựa nhấn nút, gọi **một** trong hai API submit bên dưới. Gửi JSON `{"confirmed":true,"version":"1.0"}` với `version` lấy từ bảng vừa hiển thị. Không tự động xác nhận. Chờ thành công mới chuyển màn hình.
4. Thiếu xác nhận trả 400. Nếu phiên bản đã đổi (409), tải lại nội dung và yêu cầu đọc lại. Khi nộp lại hồ sơ bị trả, thực hiện lại bước xác nhận.

`AdmissionResponse` trả về lần xác nhận thành công gần nhất qua `commitmentVersion`, `commitmentConfirmedBy` (ID chủ ngựa) và `commitmentConfirmedAt`. Hồ sơ cũ chưa có xác nhận sẽ không có các trường này.

### Chủ ngựa (`HORSE_OWNER`)

| Method | Endpoint | Mô tả | Request |
|---|---|---|---|
| `POST` | `/api/admissions` | Tạo hồ sơ nháp (`DRAFT`), trả `201` | `DossierRequest` |
| `PUT` | `/api/admissions/{id}` | Sửa hồ sơ khi đang `DRAFT` hoặc `RETURNED` | `DossierRequest` |
| `POST` | `/api/admissions/{id}/documents` | Upload giấy tờ (PDF, JPG, PNG; tối đa 10 MB) | `multipart/form-data`: query `docType` (mặc định `OTHER`) + part `file` |
| `DELETE` | `/api/admissions/{id}/documents/{docId}` | Xoá một file giấy tờ | — |
| `GET` | `/api/admissions/commitment` | Bảng nghĩa vụ giữa chủ ngựa và CLB | — |
| `POST` | `/api/admissions/{id}/submit` | Xác nhận và nộp hoặc nộp lại hồ sơ. Cần hồ sơ cá nhân đầy đủ, ảnh ngựa và ít nhất một giấy tờ | `{"confirmed":true,"version":"1.0"}` |
| `GET` | `/api/admissions/my` | Danh sách hồ sơ của tôi (`List<AdmissionResponse>`) | — |

- **`DossierRequest`:**
  ```json
  {
    "name": "Thunder Bolt",
    "birthDate": "2022-03-15",
    "sex": "MALE",
    "color": "Bay",
    "microchipId": "123456789012345",
    "registrationNo": "VN-2022-001",
    "sire": {
      "horseId": null,
      "name": "Sire Name",
      "registrationNo": "EXT-001"
    },
    "dam": {
      "horseId": 2,
      "name": null,
      "registrationNo": null
    }
  }
  ```
  > Với `sire` / `dam` (`ParentRequest`): gửi `horseId` nếu ngựa đã có trong hệ thống, hoặc gửi `name` (+ `registrationNo`) nếu là ngựa ngoài câu lạc bộ, hoặc bỏ trống/`null` nếu không rõ.

### Xem chung (`HORSE_OWNER`, `CLUB_MANAGER`, `VETERINARIAN`)

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/admissions/{id}` | Chi tiết hồ sơ (bao gồm `documents` và `exam`) |
| `GET` | `/api/admissions/{id}/documents/{docId}/file` | Xem / tải trực tiếp file giấy tờ |

Chủ ngựa có thể gọi `POST /api/admissions/{id}/reschedule-request` với `{ "reason": "Bận ngày hẹn" }` trước khi đối chiếu giấy tờ hoặc khám. Chủ ngựa có thể tiếp tục theo lịch đang hẹn. Trong khi chờ quản lý xử lý, ngày hẹn, ca khám, bác sĩ và ô đã giữ vẫn có hiệu lực.

`AdmissionResponse.rescheduleRequest` hiển thị cho chủ ngựa và quản lý. Các trạng thái là `PENDING`, `APPROVED`, `DECLINED` và `CLOSED`. Trạng thái `CLOSED` áp dụng khi hồ sơ tiếp tục đối chiếu giấy tờ hoặc kết thúc trước khi xử lý yêu cầu.

### Quản lý câu lạc bộ (`CLUB_MANAGER`)

| Method | Endpoint | Mô tả | Request |
|---|---|---|---|
| `GET` | `/api/admissions` | Hàng chờ duyệt (mặc định `SUBMITTED` + `SCHEDULED`) | Query: `status` (có thể truyền nhiều), `page=0`, `size=20` → `PageResponse<AdmissionResponse>` |
| `POST` | `/api/admissions/{id}/return` | Trả hồ sơ cho chủ ngựa bổ sung | `{ "reason": "..." }` |
| `POST` | `/api/admissions/{id}/schedule` | Hẹn ngày ngựa đến | `{ "arrivalDate": "2026-12-10", "shiftType": "MORNING" }` |
| `POST` | `/api/admissions/{id}/reschedule` | Đổi lịch trước khi đối chiếu hoặc khám. Nếu có yêu cầu đang chờ, chuyển yêu cầu sang `APPROVED` | arrivalDate, shiftType và vetId tùy chọn |
| `POST` | `/api/admissions/{id}/reschedule-request/decline` | Từ chối yêu cầu đổi lịch và giữ lịch hiện tại | `{ "reason": "..." }` |
| `POST` | `/api/admissions/{id}/wait` | Hồ sơ đã khám đủ điều kiện được chờ nhân sự, giữ ô đã đặt | { "queueReason": "NO_STAFF" } |
| `POST` | `/api/admissions/{id}/papers-check` | Đối chiếu giấy tờ. Chỉ gửi mã quét khi hồ sơ đã khai microchip | `{ "scannedMicrochipId": "123456789012345", "papersMatch": true }` |
| `POST` | `/api/admissions/{id}/admit` | Nhận ngựa và xếp ô chuồng | `{ "stallId": 1 }` |
| `POST` | `/api/admissions/{id}/reject` | Từ chối hồ sơ | `{ "reason": "..." }` |

### Bác sĩ thú y (`VETERINARIAN`)

| Method | Endpoint | Mô tả | Request |
|---|---|---|---|
| `GET` | `/api/admissions/exam-queue` | Hàng khám của bác sĩ được giao. Mỗi mục có examStage WAITING_EXAM hoặc WAITING_CONCLUSION | Query: stage tùy chọn, `page=0`, `size=20` → `PageResponse<AdmissionResponse>` |
| `POST` | `/api/admissions/{id}/exam` | Ghi kết quả khám nhập chuồng | `AdmissionExamRequest` |

- **`AdmissionExamRequest`:**
  ```json
  {
    "symptoms": "Không có triệu chứng bất thường",
    "diagnosis": "Sức khoẻ tốt, đủ điều kiện nhập chuồng",
    "healthStatus": "ELIGIBLE",
    "fitForTraining": true,
    "approvedForAdmission": true,
    "weightKg": 465.5,
    "examFee": 500000
  }
  ```

### Cấu trúc `AdmissionResponse`
```json
{
  "id": 1,
  "status": "SUBMITTED",
  "statusLabel": "Đã nộp",
  "horse": {
    "id": 10,
    "code": "HR-0010",
    "name": "Thunder Bolt",
    "birthDate": "2022-03-15",
    "sex": "MALE",
    "color": "Bay",
    "microchipId": "123456789012345",
    "registrationNo": "VN-2022-001",
    "sire": { "id": 1, "code": "HR-0001", "name": "...", "registrationNo": "...", "external": true },
    "dam": { "id": 2, "code": "HR-0002", "name": "...", "registrationNo": "...", "external": false },
    "healthStatus": "ELIGIBLE",
    "lifeStatus": "PENDING_ADMISSION",
    "stallCode": "A-01",
    "admittedAt": "2026-12-10",
    "weightKg": 465.5
  },
  "owner": {
    "id": 5,
    "fullName": "Nguyễn Văn A",
    "email": "owner@example.com",
    "phone": "0901234567"
  },
  "submittedAt": "2026-12-03T10:00:00",
  "returnReason": null,
  "arrivalDate": "2026-12-10",
  "reservedStall": { "id": 3, "code": "A-03" },
  "papersChecked": false,
  "exam": {
    "id": 1,
    "vetName": "Bác sĩ Demo",
    "examDate": "2026-12-10T09:00:00",
    "symptoms": "...",
    "diagnosis": "...",
    "healthStatus": "ELIGIBLE",
    "fitForTraining": true,
    "approvedForAdmission": true,
    "examFee": 500000
  },
  "decidedAt": null,
  "decisionReason": null,
  "documents": [
    {
      "id": 1,
      "docType": "REGISTRATION_PAPER",
      "originalName": "giay-dang-ky.pdf",
      "contentType": "application/pdf",
      "uploadedAt": "2026-12-03T09:55:00"
    }
  ],
  "createdAt": "2026-12-03T09:50:00",
  "updatedAt": "2026-12-03T10:00:00"
}
```
> Các field `null` được ẩn khỏi JSON (`@JsonInclude(NON_NULL)`). Trong danh sách (queue/my), `documents` và `exam` không được trả về.

---

## 5. Quản lý ngựa & Đăng ký ngựa (`/api/horses`)

| Method | Endpoint | Role | Mô tả |
|---|---|---|---|
| `GET` | `/api/horses` | Authenticated | Danh sách phân trang. Query: `search`, `status` (`LifeStatus`), `healthStatus` (`HealthStatus`), `registrationStatus` (`HorseRegistrationStatus`), `page=0`, `size=20` |
| `GET` | `/api/horses/{id}` | Authenticated | Chi tiết ngựa (`HorseResponse`) |
| `GET` | `/api/horses/available-stalls` | `CLUB_MANAGER` | Ô chuồng trống `[{ id, code, areaName }]` |
| `POST` | `/api/horses` | `HORSE_OWNER` hoặc `CLUB_MANAGER` | Tạo hồ sơ ngựa nháp (`201 Created`, body `SaveHorseRequest`) |
| `PUT` | `/api/horses/{id}` | `HORSE_OWNER` hoặc `CLUB_MANAGER` | Cập nhật ngựa khi `DRAFT` hoặc `REJECTED` (body `SaveHorseRequest`) |
| `POST` | `/api/horses/{id}/submit` | `HORSE_OWNER` | Xác nhận và nộp hoặc nộp lại hồ sơ với cùng JSON bắt buộc như API admissions |
| `POST` | `/api/horses/{id}/refer-to-vet` | `CLUB_MANAGER` | Gửi {arrivalDate, shiftType, stallId?, skipReason?, vetId?} để hẹn và giữ ô. Bỏ stallId để tự chọn ô hoặc vào hàng chờ khi hết chỗ. |
| `POST` | `/api/horses/{id}/cancel` | `HORSE_OWNER` | Hủy hồ sơ nháp hoặc bị trả lại khi đã có hồ sơ nhập chuồng. Body tùy chọn `{"reason":"..."}`. |
| `GET` | `/api/horses/{id}/review` | Chủ ngựa, quản lý | Hồ sơ nhập chuồng gần nhất theo quyền. Chủ ngựa xem được bản nháp của mình. Quản lý xem hồ sơ đã nộp. HTTP 204 nếu chưa có hồ sơ có thể xem |
| `POST` | `/api/admissions/{id}/exam-decision` | `VETERINARIAN` | Kết luận cho phiếu đã khám còn chờ duyệt. Gửi `{"approvedForAdmission":true}` hoặc `false`, dùng ID hồ sơ nhập chuồng |
| `POST` | `/api/horses/{id}/approve` | `CLUB_MANAGER` | Gửi {stallId?, trainerId?, vetId?}. Mặc định dùng ô đã giữ và tự phân công. |
| `POST` | `/api/horses/{id}/reject` | `CLUB_MANAGER` | Từ chối yêu cầu: `{ "reason": "..." }` |
| `DELETE` | `/api/horses/{id}` | `CLUB_MANAGER \| HORSE_OWNER` | Xoá mềm ngựa (`204 No Content`) |
| `PUT` | `/api/horses/{id}/photo` | Authenticated (chủ ngựa khi sửa) | Upload / cập nhật ảnh ngựa (`multipart/form-data`, part `file`) |
| `DELETE` | `/api/horses/{id}/photo` | Authenticated (chủ ngựa khi sửa) | Xoá ảnh ngựa (`204 No Content`) |
| `GET` | `/api/horses/{id}/documents` | Chủ sở hữu, quản lý, bác sĩ thú y theo quyền đọc | Danh sách tài liệu từ hồ sơ ngựa và hồ sơ nhập chuồng (`List<HorseDocumentResponse>`) |
| `POST` | `/api/horses/{id}/documents` | Authenticated (chủ ngựa khi sửa) | Upload tài liệu (`201 Created`): query `docType` + `multipart/form-data` part `file` |
| `PUT` | `/api/horses/{id}/documents/{documentId}` | Authenticated (chủ ngựa khi sửa) | Thay thế tài liệu: query `docType` + `multipart/form-data` part `file` |
| `DELETE` | `/api/horses/{id}/documents/{documentId}` | Authenticated (chủ ngựa khi sửa) | Xoá tài liệu (`204 No Content`) |

- **`SaveHorseRequest`:**
  ```json
  {
    "name": "Thunder Bolt",
    "breed": "THOROUGHBRED",
    "birthDate": "2022-03-15",
    "sex": "MALE",
    "color": "Bay",
    "microchipId": "123456789012345",
    "registrationNo": "VN-2022-001",
    "sireId": null,
    "damId": null,
    "external": false,
    "ownerId": null,
    "weightKg": 460.5,
    "declaredMedicalHistory": "Đã tiêm phòng đầy đủ"
  }
  ```
- **`HorseResponse`:**
  ```json
  {
    "id": 1,
    "code": "HR-0001",
    "name": "Thunder Bolt",
    "photoUrl": "https://res.cloudinary.com/...",
    "breed": "THOROUGHBRED",
    "birthDate": "2022-03-15",
    "sex": "MALE",
    "color": "Bay",
    "microchipId": "123456789012345",
    "registrationNo": "VN-2022-001",
    "sireId": null,
    "damId": null,
    "external": false,
    "ownerId": 5,
    "weightKg": 460.5,
    "declaredMedicalHistory": "Đã tiêm phòng đầy đủ",
    "healthStatus": null,
    "lifeStatus": "PENDING_ADMISSION",
    "trainerId": null,
    "vetId": null,
    "stallId": null,
    "createdAt": "2026-12-03T10:00:00",
    "registrationStatus": "DRAFT",
    "reviewReason": null,
    "reviewedAt": null,
    "reviewedById": null
  }
  ```
- **`HorseDocumentResponse`:**
  ```json
  {
    "id": 1,
    "docType": "REGISTRATION_PAPER",
    "fileUrl": "https://res.cloudinary.com/...",
    "fileName": "giay-to.pdf",
    "uploadedAt": "2026-12-03T10:05:00"
  }
  ```

---

### Hồ sơ đầy đủ, lịch sử y tế và giấy tờ

- `HorseResponse` trả thêm `trainingLocked`, `ownerName`, `stallCode`, `stableAreaName`, `sire` và `dam`. Mỗi mục bố/mẹ có ID, mã, tên, số đăng ký, giới tính, ngày sinh và cờ `external`. Các trường ID hiện có vẫn dùng được.
- `GET /api/horses/{id}/medical-history?page=0&size=20` trả bệnh án theo ngựa, mới nhất trước. Thêm `weightsOnly=true` để lấy các lần có số cân. Chủ ngựa xem ngựa của mình. Quản lý, HLV và bác sĩ xem theo phạm vi được phép. Bác sĩ có thể xem ngựa được giao khám nhập chuồng, ngựa đang phụ trách, đang theo dõi hoặc được mình tiếp nhận sự cố, điều trị tại trại.
- `GET /api/horses/{id}/documents` trả giấy tờ theo quyền riêng của chủ ngựa, quản lý và bác sĩ được giao khám nhập chuồng. Quyền xem bệnh án của HLV hoặc bác sĩ điều trị không tự cấp quyền đọc giấy tờ. Dùng cặp `source` và `id` làm khóa hiển thị. Với `source=ADMISSION`, gọi `fileUrl` kèm Bearer JWT và dùng `admissionId` để xác định phiếu gốc. API ghi giữ nguyên theo nguồn. Khi nộp phiếu nhập chuồng, giấy tờ đã tải ở một trong hai nguồn đều được chấp nhận.
- `CLUB_MANAGER` có thể tạo bản nháp với `ownerId` là tài khoản chủ ngựa đang hoạt động, và sửa hồ sơ nháp hoặc bị từ chối chưa nhập chuồng. `PUT` giữ nguyên chủ sở hữu và từ chối yêu cầu chuyển chủ.

### Kiểm tra sức khỏe ngựa đang ở trang trại

Bác sĩ thú y dùng `GET /api/horses?status=ACTIVE&page=0&size=20` để lấy danh sách ngựa đang ở trang trại, gồm cân nặng và tình trạng sức khỏe hiện tại.

| Method | Endpoint | Nội dung |
|---|---|---|
| `POST` | `/api/horses/{id}/routine-exams` | Lưu kết quả (201). Ví dụ `{"healthStatus":"MONITORING","weightKg":480.5,"note":"Theo dõi thêm","injuryLocations":["Vai","Chân trước bên trái"]}` |
| `GET` | `/api/horses/{id}/routine-exams` | Lịch sử kiểm tra định kỳ, mới nhất trước. Query `page` và `size` |

Chỉ vai trò `VETERINARIAN` gọi được hai API kiểm tra. Ngựa phải ở trạng thái `ACTIVE` để ghi kết quả. Cân nặng bắt buộc từ 50 đến 1.500 kg, tối đa một chữ số thập phân. Ghi chú tùy chọn, tối đa 1.000 ký tự. Kết quả lưu ở `medical_records` với loại `ROUTINE` và cập nhật sức khỏe, cân nặng hiện tại trên `horses` trong cùng giao dịch.

#### Vị trí chấn thương trên phiếu khám

Áp dụng cho khám định kỳ, khám sự cố, tái khám và `PATCH /api/medical-records/{id}`. Lấy các lựa chọn từ `GET /api/treatment/injury-locations`. Gửi `injuryLocations` là mảng tên theo thứ tự chọn. API trả 400 nếu có tên rỗng, trùng, null hoặc ngoài danh mục.

- Khám định kỳ cho phép bỏ qua vị trí và không bắt buộc mức độ. Vẫn gửi `healthStatus` và `weightKg` như trước.
- Khám sự cố và tái khám dùng chung một `severity` cho tất cả vị trí trên phiếu. Nếu có vị trí thì phải gửi mức độ và ngược lại. Khi xác nhận hồi phục, bỏ mức độ và bỏ danh sách hoặc gửi `[]`.
- Khi tạo và xem lịch sử, `injuryLocations` chứa đầy đủ vị trí hoặc `[]`. Trường `injuryLocation` trả vị trí đầu tiên hoặc null. Phiếu cũ có một vị trí cũng trả về mảng một phần tử. Với khám sự cố, đọc hai trường trong `exam`.
- Khi sửa, bỏ qua cả hai trường để giữ nguyên. Gửi `injuryLocations` để thay toàn bộ danh sách. Có thể gửi `[]` để xóa vị trí nếu phiếu không có mức độ. FE cũ chỉ gửi `injuryLocation` sẽ thay vị trí đầu tiên, giữ các vị trí khác không trùng. Nếu gửi cả hai trường thì vị trí đơn phải khớp phần tử đầu tiên.

#### Cấu hình lịch khám theo khu chuồng

Club Manager chọn khu chuồng, ngày bắt đầu và ca khám thứ Hai. Mỗi khu đã cấu hình chỉ khám định kỳ một lần mỗi tuần, trừ ngày nghỉ CLB.

```json
{
  "startDate": "2026-12-14",
  "intervalWeeks": 1,
  "shifts": {"MONDAY": "MORNING"}
}
```

| Vai trò | API | Cách dùng |
|---|---|---|
| Club Manager | `GET /api/stable-areas` | Bỏ các khu có `medicineStore=true`. |
| Club Manager | `GET /api/routine-exams/plans` | Trả `today`, `areas` (id, name của mọi khu nuôi, kể cả khu chưa có kế hoạch, trừ kho thuốc), `plans` và `rounds` từ đầu tuần đến hết thứ Hai kế tiếp. Ghép theo `areas[].id = plans[].areaId = rounds[].areaId`. Lưu hoặc dừng riêng từng khu và giữ bản nháp khu khác. Mỗi lượt có `areaId`, `areaName`, `scheduledFor`, `shiftType` và danh sách `onDuty` gồm mã, tên các bác sĩ trực. |
| Club Manager | `PUT /api/routine-exams/plans/{areaId}` | Tạo hoặc thay toàn bộ cấu hình bằng JSON trên. Dùng ngày hiện tại hoặc tương lai khi tạo. Khi sửa có thể giữ ngày bắt đầu cũ. |
| Club Manager | `DELETE /api/routine-exams/plans/{areaId}` | Dừng lặp. Gỡ các lượt từ hôm nay chưa có kết quả. Lượt đã ghi phiếu và lịch sử vẫn được giữ. |
| Bác sĩ | `GET /api/routine-exams/schedule` | Xem các ngựa cần khám ở khu thuộc đúng ca đang được giao. Chủ nhật xem được cả lịch thứ Hai hôm sau. Nhóm theo `areaId` và `scheduledFor`, hiện `shiftType`, `onDuty` và trạng thái `UPCOMING`, `DUE`, `OVERDUE` hoặc `COMPLETED`. |
| Bác sĩ | `GET /api/routine-exams/reminders` | Thông báo lịch còn thuộc ca của mình. Đánh dấu đã đọc qua `POST /api/notifications/{id}/read`. |

- Cố định `intervalWeeks=1` và chỉ gửi `MONDAY` với `MORNING` hoặc `AFTERNOON`. Lịch cũ được chuẩn hóa khi sinh tuần, mặc định sáng nếu chưa chọn ca thứ Hai.
- Máy chủ sinh lịch lúc 00:00 thứ Hai theo giờ Việt Nam, tạo trước cả thứ Hai kế tiếp để kịp nhắc vào Chủ nhật. Hệ thống cũng tạo lịch khi lưu cấu hình và khi khởi động lại. Khu chưa cấu hình không có lịch tự động. Ngày nghỉ trong lịch CLB được ẩn khỏi lịch khám và không gửi nhắc ca.
- Hệ thống kiểm tra 5 phút một lần trong ngày trước khám. Mỗi bác sĩ trực đúng ca nhận một thông báo cho mỗi khu, ngày và ca có ngựa cần khám. Nếu ca trống, quản lý được nhắc bổ sung lịch trực qua `POST /api/vet-shifts`. Không truyền mã bác sĩ vào lịch lặp. Khi đổi lịch trực, quyền khám và danh sách người nhận cũng đổi theo.
- Khi ghi phiếu theo lịch, gửi thêm `scheduledFor` và `stallId`. Máy chủ kiểm tra lại ca trực và ô đang có ngựa. Lịch đến hạn hoặc quá hạn trong tuần hiện tại mới được lưu. Bác sĩ ngoài ca nhận `403`. Khi đã có kết quả hoặc lịch không còn hợp lệ, API trả `409`. Tải lại danh sách để thấy phiếu đồng nghiệp đã lưu. Phiếu ngoài lịch vẫn dùng dữ liệu cũ và không đánh dấu hoàn thành lượt khám.


### Theo dõi điều trị

Chỉ bác sĩ thú y được gọi các API dưới đây. Kết quả khám định kỳ `MONITORING`, `INJURED` hoặc `QUARANTINE` đánh dấu ngựa đang hoạt động là cần theo dõi. Ngựa cũ có một trong những tình trạng này cũng xuất hiện trong hàng chờ.

| Method | Endpoint | Nội dung |
|---|---|---|
| `GET` | `/api/treatment/queue` | Ngựa cần theo dõi hoặc còn khóa tập, kể cả khi đã xác nhận hồi phục. Query `page` và `size` |
| `GET` | `/api/horses/{id}/treatment-exams` | Lịch sử điều trị và tái khám, mới nhất trước. Query `page` và `size` |
| `POST` | `/api/horses/{id}/treatment-exams` | Bắt buộc có `diagnosis` và `recovered`. Có thể gửi triệu chứng, phác đồ, mức độ và vị trí chấn thương, ngày hẹn, cân nặng, `examFee` và `medicines`. Xem [cách gửi đơn thuốc và xác nhận hồi phục](#flow-03). |

Gửi `recovered: true` sau khi tái khám và xác nhận hết bệnh. Hệ thống lưu bệnh án `FOLLOW_UP`, đổi trạng thái ngựa sang `ELIGIBLE` và đóng theo dõi trong cùng giao dịch. Khám định kỳ trả `409` nếu chọn `ELIGIBLE` khi ngựa còn cần xác nhận hết bệnh qua phiếu tái khám.

Manager không thấy bản nháp qua danh sách ngựa. Đường đọc trực tiếp chi tiết, giấy tờ và bệnh án nháp trả HTTP 404 cho Manager. Chủ ngựa vẫn đọc được bản nháp của mình.

**Trình tự nhập chuồng từ hồ sơ ngựa**

1. Quản lý đặt hẹn bằng POST /api/horses/{id}/refer-to-vet. Kiểm tra kết quả qua GET /api/horses/{id}/review. Response có trạng thái SCHEDULED và reservedStall, hoặc WAITING_STALL và queue nếu hết ô tự chọn. Quản lý có thể hẹn lại cho hồ sơ đang chờ khi có ô.
2. Khi ngựa đến, quản lý gọi POST /api/admissions/{admissionId}/papers-check và gửi papersMatch cùng scannedMicrochipId nếu có quét. Hồ sơ đã đối chiếu mới xuất hiện trong hàng khám của bác sĩ.
3. Khi hồ sơ đang chờ xử lý, chủ ngựa chỉ được xem. Các yêu cầu hủy hoặc xác nhận tiếp tục chờ trả HTTP 409. Hồ sơ hàng chờ không hết hạn do thiếu xác nhận của chủ ngựa. Quản lý được hủy hồ sơ đang chờ bằng lý do.
4. Sau khi bác sĩ xác nhận đủ điều kiện, quản lý gọi POST /api/horses/{id}/approve hoặc POST /api/admissions/{id}/admit. Nếu thiếu nhân sự, quản lý chọn NO_STAFF qua /wait. Hồ sơ giữ kết quả khám và ô đã đặt, tiếp tục nhận ngựa qua hai API trên khi đủ người.

### Rút ngựa khỏi CLB (BR-10)

Chủ ngựa báo trước **ít nhất 30 ngày theo lịch Việt Nam**, tính cả cuối tuần và ngày lễ. Nếu gửi ngày 22/12/2026, ngày rút sớm nhất là 21/01/2027. Ngày rút do chủ ngựa chọn cũng là ngày sớm nhất Manager có thể ghi nhận bàn giao.

| Method | Endpoint | Quyền và cách dùng |
|---|---|---|
| POST | `/api/horses/{id}/withdrawal-requests` | `HORSE_OWNER` gửi cho ngựa của mình đang `ACTIVE`. Trả 201 và thông tin yêu cầu. |
| GET | `/api/horse-withdrawal-requests` | `HORSE_OWNER` xem của mình, `CLUB_MANAGER` xem toàn CLB. Có thể lọc theo `horseId`, `status`, phân trang `page=0&size=20` (tối đa 100). Trả `PageResponse` theo ngày rút tăng dần. |
| POST | `/api/horses/{id}/withdrawal-requests/{requestId}/cancel` | Chủ ngựa hủy yêu cầu đang chờ trước khi bàn giao. Không cần body. Gửi lại sẽ tính 30 ngày từ lần gửi mới. |
| POST | `/api/horses/{id}/departure` | Manager ghi nhận ngày thực tế khi bàn giao, ví dụ `{"type":"WITHDRAWN","departureDate":"2027-01-21"}`. |

Khi gửi yêu cầu, có thể bỏ toàn bộ body để chọn ngày sớm nhất. Cả hai trường đều tùy chọn. Lý do tối đa 500 ký tự.

```json
{
  "withdrawalDate": "2027-01-21",
  "reason": "Chuyển ngựa về trang trại gia đình"
}
```

Mỗi yêu cầu trả về `id`, `horseId`, `horseCode`, `horseName`, `ownerId`, `ownerName`, `requestedAt`, `withdrawalDate`, `reason`, `status`, `readyForHandover`, `closedAt` và `departedAt` (ngày thực tế khi đã rút).

- `PENDING` đang chờ bàn giao. `readyForHandover` chuyển thành `true` từ ngày rút dự kiến. Ngựa vẫn ở CLB cho đến khi Manager ghi nhận bàn giao.
- `CANCELLED` chủ ngựa đã hủy. `COMPLETED` đã bàn giao. `CLOSED` ngựa đã rời CLB vì lý do khác.
- Ngày yêu cầu quá sớm trả 400. Gửi trùng, hủy yêu cầu đã đóng, bàn giao khi chưa có yêu cầu hoặc ghi ngày bàn giao trước ngày rút đã chọn đều trả 409. Ngày bàn giao trong tương lai trả 400.

## 6. Chuồng, Thông báo & Cấu hình Upload

### Ô chuồng (`/api/stalls`)
- **`GET /api/stalls/available`** (`CLUB_MANAGER`): Danh sách ô chuồng còn trống.
  ```json
  [
    {
      "id": 1,
      "code": "A-01",
      "areaName": "Khu A",
      "groomName": "Người chăm ngựa Demo"
    }
  ]
  ```

### Thông báo (`/api/notifications`)
- **`GET /api/notifications?page=0&size=20`** (Authenticated): Danh sách thông báo của user hiện tại, mới nhất trước (`PageResponse<NotificationResponse>`).
  ```json
  {
    "id": 1,
    "title": "Hồ sơ đã được duyệt",
    "content": "...",
    "link": "/admissions/1",
    "read": false,
    "createdAt": "2026-12-03T10:00:00"
  }
  ```
- **`GET /api/notifications/unread-count`** (Authenticated): Số thông báo chưa đọc.
  ```json
  { "count": 3 }
  ```
- **`POST /api/notifications/{id}/read`** (Authenticated): Đánh dấu thông báo đã đọc (`200 OK`).

### Giới hạn Upload (`/api/upload-limits`)
- **`GET /api/upload-limits`** (Authenticated): Lấy cấu hình kích thước upload từ backend. Giá trị `-1` nghĩa là ứng dụng không đặt giới hạn cho trường tương ứng. Cloudinary có thể đặt giới hạn riêng.
  ```json
  {
    "maxFileBytes": -1,
    "maxRequestBytes": -1,
    "photoTypes": ["image/jpeg", "image/png", "image/webp"],
    "maxVideoFileBytes": 104857600,
    "maxVideoFiles": 10,
    "videoTypes": ["video/mp4", "video/webm", "video/quicktime"]
  }
  ```
  Ba trường video là mới (các trường cũ giữ nguyên). `maxVideoFileBytes` mặc định 100 MB, đổi bằng biến môi trường `UPLOAD_MAX_VIDEO_BYTES` (`-1` = không giới hạn).

---

## 7. Danh sách Enum tham chiếu

| Enum | Giá trị |
|---|---|
| `RoleCode` | `CLUB_MANAGER`, `HEAD_TRAINER`, `VETERINARIAN`, `GROOM`, `HORSE_OWNER` |
| `HorseSex` | `MALE`, `FEMALE`, `GELDING` |
| `HorseBreed` | `THOROUGHBRED`, `ARABIAN`, `ANGLO_ARAB`, `QUARTER_HORSE`, `STANDARDBRED`, `APPALOOSA`, `VIETNAMESE_LOCAL`, `CROSSBRED`, `OTHER` |
| `HealthStatus` | `ELIGIBLE`, `MONITORING`, `INJURED`, `QUARANTINE` |
| `LifeStatus` | `PENDING_ADMISSION`, `NOT_ADMITTED`, `ACTIVE`, `RETIRED`, `SOLD`, `WITHDRAWN`, `DECEASED`, `EXTERNAL` |
| `AdmissionStatus` | `DRAFT`, `SUBMITTED`, `RETURNED`, `SCHEDULED`, `ADMITTED`, `REJECTED` |
| `HorseRegistrationStatus` | `DRAFT`, `SUBMITTED`, `APPROVED`, `REJECTED` |
| `DocumentType` | `REGISTRATION_PAPER`, `OWNERSHIP_PROOF`, `VACCINATION_BOOK`, `OTHER` |

## Lịch trực thú y và phân công khám nhập chuồng

| API | Quyền và dữ liệu |
|---|---|
| GET /api/vet-shifts?weekOf=2030-01-07 | Quản lý xem toàn bộ. Thú y chỉ xem ca của mình. Ngày bất kỳ trong tuần được quy về thứ Hai. |
| POST /api/vet-shifts/generate-week?weekOf=2030-01-07 | Giữ ca đã có bác sĩ hoạt động và bỏ qua ngày lễ. Thứ Hai đến thứ Bảy bổ sung một bác sĩ cho mỗi ca trống. Chủ nhật xếp cùng một bác sĩ cho cả hai ca cấp cứu. |
| POST /api/vet-shifts | Quản lý tạo lịch bằng JSON gồm vetId, shiftDate và shiftType. |
| PUT hoặc DELETE /api/vet-shifts/{id} | Quản lý cập nhật hoặc xóa ca. Body PUT giống POST. Nếu ca có hồ sơ khám chưa xong, hệ thống báo quản lý. |
| GET /api/club-holidays | Quản lý xem ngày nghỉ. |
| PUT hoặc DELETE /api/club-holidays/{date} | Quản lý lưu ngày nghỉ với JSON {"name":"Tên ngày lễ"} hoặc xóa ngày nghỉ. Phải dời hoặc xóa ca đã xếp trước khi lưu ngày nghỉ. |
| PUT /api/admissions/{id}/assigned-vet | Quản lý gửi {"vetId":42}. Người thay thế phải đang trực buổi hẹn. API chỉ cho đổi trước khi có phiếu khám. |

Ca Chủ nhật có `emergencyOnly: true`. Hiển thị “Trực cấp cứu” và loại ca này khỏi danh sách khám nhập chuồng và khám định kỳ. Nếu tuần đã có lịch, gọi lại `generate-week` để bổ sung ca trống. Để đổi người trực cả ngày, xóa hai ca cũ rồi xếp lại cùng một bác sĩ cho cả hai ca.

API chăm sóc dự phòng trả HTTP 400 nếu đặt hoặc đổi lịch `VACCINATION` sang Chủ nhật, hoặc xác nhận hoàn thành tiêm phòng vào Chủ nhật theo giờ Việt Nam. Lịch tiêm tự sinh trùng Chủ nhật chuyển sang thứ Hai.

MORNING áp dụng từ 08:00 đến 12:00. AFTERNOON áp dụng từ 13:00 đến 17:00. Ba API đặt hẹn refer-to-vet, schedule và reschedule đều cần arrivalDate và shiftType. Truyền vetId khi muốn chọn bác sĩ đúng ca hoặc bỏ trống để hệ thống tự chọn. Nếu có ô nhưng chưa có bác sĩ trực, API trả HTTP 409 để quản lý bổ sung lịch. API chi tiết hồ sơ trả shiftType, assignedVetId và assignedVetName. Chỉ bác sĩ được giao nhận thông báo về buổi hẹn.

Bác sĩ lấy hàng chờ bằng GET /api/admissions/exam-queue. Quyền được kiểm tra lại khi truy cập hồ sơ, danh sách giấy tờ, lịch sử y tế, tải tệp và gửi phiếu khám. Đường dẫn fileUrl của giấy tờ ngựa và giấy tờ nhập chuồng là đường dẫn API. Gửi Authorization khi tải.

## Quản lý khu, ô chuồng và phân ô cho ngựa

Các API này dành cho CLUB_MANAGER.

| API | Nội dung |
|---|---|
| GET /api/stable-areas | Danh sách khu, gồm cờ cách ly và kho thuốc. |
| POST /api/stable-areas, PUT /api/stable-areas/{id} | Tạo hoặc sửa khu với name, description và quarantine. |
| GET /api/stalls?areaId=1 | Xem ô chuồng, trạng thái, nhân viên chăm sóc và ngựa hiện đang ở ô. Bỏ areaId để xem tất cả. |
| POST /api/stalls, PUT /api/stalls/{id} | Tạo hoặc sửa ô với code, areaId và groomId tùy chọn. |
| PATCH /api/stalls/{id}/status | Gửi {"status":"MAINTENANCE"}, CLOSED hoặc AVAILABLE cho ô đang trống. |
| POST /api/horses/{horseId}/stall-assignments | Xếp hoặc chuyển ô cho ngựa ACTIVE với {"stallId":2,"reason":"Chuyển sang khu yên tĩnh"}. |
| GET /api/horses/{horseId}/stall-assignments | Xem lịch sử xếp/chuyển, thời điểm vào và ra, người thực hiện và lý do. |

Thao tác chuyển ô đóng bản ghi ở ô cũ, mở bản ghi ở ô mới và cập nhật trạng thái hai ô trong cùng giao dịch. Ngựa đang chờ nhập chuồng tiếp tục được xếp ô qua API duyệt nhập chuồng.

<a id="flow-03"></a>
## Flow 03 · Khám, điều trị và dự phòng

Xem [hướng dẫn triển khai FE](FE_FLOW_03.md) để biết từng vai trò cần màn hình nào, khi nào bật nút xử lý, dữ liệu nào cần tải lại và các tình huống cần kiểm thử.

### Từ sự cố đến bệnh án

| Vai trò | API | Cách dùng |
|---|---|---|
| Groom | GET /api/incidents/reportable-horses | Ngựa đang ở ô chuồng được giao |
| Groom | POST /api/incidents/condition-reports | JSON gồm horseId và description từ 1 đến 1.000 ký tự. Có thể thêm incidentType, mặc định OTHER. Không cần ảnh |
| Groom | POST /api/care-tasks/{id}/confirm | Gửi abnormal=true để tạo cùng loại báo cáo từ việc chăm sóc và note, không cần gọi API báo cáo lần hai |
| Groom, bác sĩ | GET /api/incidents/notifications | Thông báo chưa đọc của chính mình. Hỗ trợ page và size |
| Groom, bác sĩ | GET /api/incidents/{id} | Mở báo cáo theo mã ở cuối link thông báo |
| Groom, bác sĩ | POST /api/notifications/{notificationId}/read | Đánh dấu đã đọc khi mở báo cáo thành công |
| Groom | POST /api/incidents | multipart/form-data gồm horseId, incidentType, description và 1–5 ảnh photos. Sốt và dấu hiệu đau bụng được đánh dấu khẩn |
| Bác sĩ | GET /api/incidents | Lọc theo status, horseId, urgent, page và size |
| Bác sĩ | POST /api/incidents/{id}/acknowledge | Nhận xử lý sự cố OPEN, chuyển thành IN_PROGRESS |
| Bác sĩ đã tiếp nhận | POST /api/incidents/{id}/exam | Tạo bệnh án INCIDENT, đóng sự cố và trả về exam cùng lock nếu đặt khóa mới |
| Bác sĩ | GET /api/treatment/injury-locations | Danh mục vị trí hợp lệ |
| Bác sĩ, HLV, quản lý | GET /api/treatment/health-map | Khu, ô, ngựa, trạng thái sức khỏe và khóa tập |
| Bác sĩ lập phiếu | PATCH /api/medical-records/{id} | Trong 24 giờ, sửa các trường lâm sàng. Chỉ đổi mức độ của bệnh án mới nhất khi chưa hồi phục. Không điều chỉnh thuốc hay phí đã ghi |
| Bác sĩ | POST /api/medical-records/{id}/notes | Thêm ghi chú bằng đối tượng có trường note, kể cả sau 24 giờ |

Báo cáo Groom ưu tiên bác sĩ phụ trách ngựa nếu đang trực và khả dụng. Nếu người đó ngoài ca, bác sĩ đang trực nhận báo cáo. Nếu không có người trực khả dụng, hệ thống chỉ báo Manager. Bác sĩ không thể tiếp nhận hoặc đóng trực tiếp báo cáo OPEN khi ca trống (403). Dùng `canAcknowledge` từ `GET /api/incidents/{id}` để hiển thị nút Tiếp nhận theo quyền của tài khoản ở ca hiện tại. Khi tiếp nhận, bác sĩ chuyển báo cáo sang IN_PROGRESS và Groom nhận thông báo. Khi bác sĩ lưu bệnh án, hệ thống đóng báo cáo và gửi lại tình trạng, lưu ý, thông tin khóa tập và ngày tái khám nếu có.

Ví dụ khám sự cố có kê thuốc và chủ động khóa tập. Thay supplyId bằng mã thuốc có tồn thực tế.

```json
{
  "symptoms": "Đi khập khiễng",
  "diagnosis": "Chấn thương chân trước",
  "injuryLocations": ["Chân trước bên trái", "Vai"],
  "severity": "MILD",
  "careWarning": "Báo lại nếu tình trạng thay đổi",
  "placeLock": true,
  "lockReason": "Cần nghỉ tập đến khi tái khám",
  "treatmentPlan": "Theo dõi theo chỉ định của bác sĩ",
  "followUpDate": "2030-02-11",
  "groomChecklist": ["Sưng chân trước bên trái"],
  "examFee": 150000,
  "medicines": [
    {"supplyId": 12, "quantity": 2, "durationDays": 2, "dosage": "Liều ghi trên phiếu mẫu", "instructions": "Dữ liệu thử"}
  ]
}
```

- Khi khám sự cố cần symptoms và diagnosis. Nếu có chấn thương, gửi cả severity và injuryLocations. MILD chuyển sang MONITORING, MODERATE và SEVERE chuyển sang INJURED. Ngựa đang cách ly vẫn được giữ cách ly. SEVERE tự khóa tập với lý do mặc định “Chấn thương nặng”. Nếu bác sĩ chủ động khóa bằng placeLock=true, lockReason phải có nội dung và tối đa 500 ký tự. Chỉ khi khám sự cố mới được gửi careWarning, tối đa 250 ký tự. Có thể gửi lưu ý này mà không khóa tập. Nếu không có chấn thương mới, gửi healthStatus là ELIGIBLE hoặc MONITORING. Chỉ tái khám mới được xác nhận hồi phục.
- Lấy thuốc từ GET /api/supplies?category=MEDICINE và số lượng từ GET /api/supplies/stocks. Mỗi thuốc chỉ xuất hiện một lần. Trường prescription cũ chỉ lưu văn bản. Mảng medicines mới tạo giao dịch kho và chi phí MEDICAL theo giá danh mục. Nếu thiếu tồn, API trả 409 và hoàn tác cả lần khám. Chỉ thức ăn được phép âm kho.
- POST /api/horses/{id}/treatment-exams dùng cùng các trường khám và bắt buộc recovered. GET /api/horses/{id}/medical-history gồm cả lần khám sự cố, lần tái khám, thuốc, ghi chú, phí khám và chỉ số khi nhập chuồng. GET /api/horses/{id}/treatment-exams chỉ trả các lần tái khám.
- Khi ngựa bị khóa, chấn thương hoặc cách ly, hệ thống hủy lượt đăng ký còn hiệu lực của giải chưa diễn ra, gỡ phí đăng ký chưa lập hóa đơn và báo chủ ngựa cùng HLV đã đăng ký. Gỡ khóa không phục hồi lượt đua.

### Sức khỏe hằng ngày của Groom

Xem [hướng dẫn tích hợp và mẫu JSON](FE_FLOW_03.md#phiếu-sức-khỏe-hằng-ngày-và-tái-khám). Áp dụng từ migration `V30__daily_health_checks.sql` nếu quản lý lược đồ bằng SQL.

| Endpoint | Người dùng và chức năng |
|---|---|
| `GET /api/groom/daily-health-checks` | Groom lấy danh sách ngựa đang chăm hôm nay và biểu mẫu từng ngựa. |
| `POST /api/horses/{id}/daily-health-checks` | Groom ghi một lần/ngày, tự mở sự cố khi có bất thường. |
| `GET /api/horses/{id}/daily-health-checks` | Groom đang chăm hoặc bác sĩ phụ trách đọc lịch sử, có phân trang. |

Khi tiếp tục điều trị, gửi `followUpDate` và các mục chỉ định riêng trong `groomChecklist`. Chỉ định kéo dài đến khi thực sự tái khám. Bác sĩ có thể gửi `clearance` cùng `recovered=true` trong phiếu tái khám để mở khóa ngay. Không dùng phiếu Groom làm phiếu đánh giá của bác sĩ.

### Khóa tập và gỡ khóa

- Bác sĩ gửi POST /api/horses/{horseId}/training-lock với {"reason":"Nghi chấn thương"}. Hệ thống ghi nhận khóa, hủy buổi Vừa/Nặng từ hôm nay và giữ lịch Nhẹ. Kiểm tra sức khỏe vẫn áp dụng khi bắt đầu tập. Kết quả có canceledSessions, inProgressSessionIds và warnings. Trường blockedSessions luôn bằng 0 để tương thích.
- Buổi IN_PROGRESS được cảnh báo. HLV phụ trách có thể dừng và hủy buổi khi đang khóa. Buổi đã hủy không tự xếp lại.
- Nếu dùng luồng gỡ khóa riêng, phải đến ngày và ca tái khám đã hẹn. Gỡ khóa cần một phiếu: checklist mới nhất trong hôm nay của đợt khóa có kết luận READY_FOR_CLEARANCE. Sau đó gửi POST /api/horses/{horseId}/training-lock/lift kèm reason. Nếu chưa có phiếu tái khám hồi phục của đợt khóa, hệ thống tự lưu một bệnh án FOLLOW_UP có recovered=true, chuyển ngựa sang ELIGIBLE và kết thúc đợt điều trị. Nếu thiếu phiếu, hoặc có lần khám sau phiếu kết luận ngựa còn bệnh, API trả 409. HLV và chủ ngựa được thông báo sau khi gỡ.
- GET /api/horses/{horseId}/injury-checks?weekOf=YYYY-MM-DD trả currentTemplate và clearance. Khi ngựa đang khóa có hẹn tái khám hoặc đã xác nhận hồi phục, chỉ bật đánh giá riêng nếu clearance khác null. Gửi POST /api/horses/{horseId}/injury-checks/clearance với cùng cấu trúc phiếu, decision=READY_FOR_CLEARANCE và planId nếu có mẫu. Phiếu bổ sung không dùng để mở khóa.
- Mỗi ngựa có tối đa một FOLLOW_UP mỗi ngày theo giờ Việt Nam, kể cả bệnh án do thao tác mở khóa tạo ra. Nếu đã có phiếu hồi phục hợp lệ, hệ thống dùng lại phiếu đó. Nếu hôm nay đã có phiếu chưa hồi phục, API trả 409 và giữ khóa. Sự cố mới được khám riêng qua POST /api/incidents/{id}/exam sau khi tiếp nhận.
- GET /api/horses/{horseId}/training-lock trả lịch sử và recoveryRecordId cho bác sĩ, quản lý, HLV và chủ của ngựa.

### Nhập chuồng và chăm sóc dự phòng

- POST /api/admissions/{id}/exam nhận thêm heartRateBpm, respiratoryRate, temperatureC và ba ngày lastVaccinationDate, lastDewormingDate, lastFarrierDate. Gửi đủ bộ ba chỉ số hoặc bỏ cả bộ nếu dùng client cũ. Phí khám nhập chuồng chỉ được ghi khi nhận ngựa. Khám định kỳ, khám sự cố và tái khám nhận examFee tùy chọn.
- Khi nhận ngựa, mỗi ngày chăm sóc đã biết tạo một lịch standardInterval. Nếu Manager chưa chọn chu kỳ theo ngày, mặc định tiêm phòng sau 6 tháng, tẩy giun sau 3 tháng và chăm sóc móng sau 6 tuần. Đọc từ care.vaccination_months, care.deworming_months và care.farrier_weeks trong system_settings.
- Bác sĩ tạo lịch qua POST /api/preventive-care với {"horseId":12,"type":"VACCINATION","schedule":{"dueDate":"2030-02-10","repeatEveryDays":90,"note":"Tiêm nhắc"}}. Có ba loại VACCINATION, DEWORMING và FARRIER. Bỏ repeatEveryDays để tạo lịch thủ công một lần.
- Mỗi ngựa chỉ có một lịch SCHEDULED cho từng loại VACCINATION và DEWORMING, kể cả lịch quá hạn. Nếu trùng, API trả 409 PREVENTIVE_CARE_ALREADY_SCHEDULED kèm lịch hiện có. Cho phép sửa hoặc hủy lịch này. FARRIER giữ nguyên.
- Bác sĩ và quản lý xem GET /api/preventive-care với horseId và status tùy chọn. Giao diện tô đỏ lịch có overdue bằng true. Bác sĩ sửa qua PUT /api/preventive-care/{id} với nội dung schedule, hoàn tất qua POST /api/preventive-care/{id}/complete hoặc hủy qua POST /api/preventive-care/{id}/cancel.
- Hệ thống nhắc lúc 07:00 giờ Việt Nam theo hai mốc của Manager (mặc định trước hạn 7 ngày và 1 ngày). Lịch đến hạn chưa được nhắc lần cuối sẽ được nhắc bù một lần. Người nhận là bác sĩ phụ trách hoặc nhóm bác sĩ đang hoạt động nếu chưa có bác sĩ phù hợp. Chu kỳ kế tiếp tính từ ngày thực hiện.

## Flow 02 · Kết quả buổi tập và phiên đăng nhập (change `flow2-evaluation-visibility`)

### Trường mới trong phản hồi buổi tập
Mọi API trả buổi tập (`GET /api/training-sessions`, `/{id}`, chi tiết giáo án, tạo/sửa/hoàn thành/đánh giá) có thêm:
`heartRateBpm`, `temperatureC`, `speedKmh`, `vitalsRecordedAt` — lấy từ lần nhập mới nhất của bác sĩ, `null` khi chưa nhập.
`distanceM` vẫn là **cự ly kế hoạch**, chưa có quãng đường thực tế.

### Chủ ngựa xem lịch và kết quả
`GET /api/owner/horses/{horseId}/training-sessions?page=0&size=20` (role `HORSE_OWNER`, `size` tối đa 50, `PageResponse`),
sắp theo `sessionDate` giảm dần. Trả cả buổi sắp tới, đã tập và đã huỷ (kèm `cancelReason`). Ngựa của chủ khác: `403`.

**Quy tắc che kết quả:** với chủ ngựa, buổi chưa được HLV đánh giá (`evaluatedAt == null`) có `rating`, `trainerComment` = `null`,
`videoUrls` = `[]` và bốn trường chỉ số = `null`; trường lịch (ngày, giờ, cường độ, cự ly, trạng thái) vẫn hiện. Áp dụng cả ở
`GET /api/training-sessions/{id}` và chi tiết giáo án. Sau khi đánh giá thì hiện đủ.

### Thông báo bác sĩ
Khi HLV lưu đánh giá, bác sĩ nhận thông báo (link `/vet/training-sessions/{id}`) ở mọi mức cường độ: bác sĩ phụ trách ngựa;
chưa có thì bác sĩ trực ca của buổi; không ai trực thì mọi bác sĩ đang hoạt động. Không đổi hạn nhập chỉ số 24 giờ.

### Phiên đăng nhập 24 giờ cố định
`expiresAt` trong phản hồi đăng nhập cách lúc đăng nhập đúng 24 giờ (mặc định `app.jwt.expiration-minutes` = 1440), không gia hạn
theo hoạt động; hết hạn thì mọi API trả `401`. **FE cần:** chuyển lưu token từ `sessionStorage` sang `localStorage`, tự đăng xuất khi
`Date.now() >= expiresAt`, không lưu mật khẩu hay dữ liệu nhạy cảm khác.
**Lưu ý BE:** `TokenBlacklist` nằm trong bộ nhớ, restart server làm mất danh sách thu hồi (token đã đăng xuất dùng lại được đến 24 giờ).
Server deploy đã đặt biến `JWT_EXPIRATION_MINUTES` thì giá trị đó thắng mặc định mới: cần kiểm tra và bỏ/đổi thành 1440.

## Flow 02 · Đặt buổi tập theo ca (change `flow2-shift-booking`) — **BREAKING**

> BE và FE phải phát hành cùng lúc: request tạo/sửa buổi tập đổi hợp đồng (lần thứ hai liên tiếp sau khi thêm `endTime`).

### Request tạo/sửa buổi tập
`POST /api/training-plans/{planId}/sessions` và `PUT /api/training-sessions/{id}`:
```json
{ "sessionDate": "2026-12-17", "shift": "MORNING", "distanceM": 1400, "volume": "3 vòng",
  "surface": "TURF", "intensity": "LIGHT" }
```
- **Groom do BE tự lấy** theo ngày tập: người đang chăm ngựa vào ngày đó (Groom chính, hoặc Groom trực thay nếu Manager đã bố trí). Head Trainer **không chọn và không đổi** Groom. `groomId` trong request (nếu FE cũ còn gửi) bị bỏ qua; `PUT /api/training-sessions/{id}/groom` đã bỏ. Một Groom được giao nhiều buổi cùng ca (mỗi ngựa một buổi). Ngựa chưa có Groom nào: `409`, `code = NO_GROOM_ASSIGNED`.
- Khi Manager bố trí hoặc kết thúc **trực thay**, hoặc đổi Groom chính, BE tự cập nhật Groom của các buổi **chưa bắt đầu** (Đã lên lịch, Tạm chặn) trong thời gian đó và gửi thông báo gộp cho người nhận và người mất buổi. Buổi đang tập, đã tập, đã huỷ giữ nguyên.
- **Bỏ** `startTime`, `endTime` (gửi lên sẽ bị bỏ qua). **Bắt buộc** `shift`: `MORNING` (08:00-12:00) hoặc `AFTERNOON` (13:00-17:00); thiếu thì `400` với `errors.shift`.
- Response vẫn trả `startTime`, `endTime` (suy từ ca; buổi cũ trả giờ đã lưu và `shift = null`), thêm `shift`, `canceledAt`, `canceledByName` ("Hệ thống" khi tự huỷ; `null` ở buổi huỷ trước đây).

### Luật cho FE chặn trước (BE vẫn kiểm tra)
- Đặt được **mọi ngày, kể cả hôm nay và Chủ nhật**, miễn là **ca chưa bắt đầu** theo giờ Việt Nam (ca sáng bắt đầu 08:00, ca chiều 13:00). Ca đã bắt đầu hoặc đã qua: `400` "Ca tập này đã bắt đầu hoặc đã qua, chỉ đặt được ca chưa bắt đầu." Ví dụ 10:00 vẫn đặt được ca chiều hôm nay, không đặt được ca sáng hôm nay.
- **Sửa, dời, huỷ** được khi ca của buổi **chưa bắt đầu** (kể cả buổi đặt trong ngày); từ giờ bắt đầu ca: `409`, `code = TRAINING_DAY_LOCKED`. Ẩn nút sửa/huỷ khi ca đã bắt đầu. Dời sang ca đã bắt đầu bị từ chối như khi đặt mới.
  Ngoại lệ: **huỷ** vẫn được khi ngựa bị khoá huấn luyện, Chấn thương hoặc Cách ly.
- Mỗi ca: **một Head Trainer giữ ca** (người đặt đầu tiên), tối đa **3 ngựa** (cấu hình `training.max_horses_per_shift`). Huỷ buổi cuối thì ca được trả.

### Mã lỗi mới trong body lỗi
Body lỗi có thêm trường `code` (chỉ khi lỗi mang mã; lỗi thường không có trường này nên FE cũ không vỡ):

| `code` | HTTP | Khi nào |
| --- | --- | --- |
| `SHIFT_HELD` | 409 | Ca đã có Head Trainer khác giữ |
| `SHIFT_FULL` | 409 | Ca đã đủ 3 ngựa |
| `SHIFT_ALREADY_BOOKED_FOR_HORSE` | 409 | Ngựa đã có buổi trong ca này |
| `TRAINING_DAY_LOCKED` | 409 | Sửa/dời/huỷ khi ca của buổi đã bắt đầu |
| `NO_GROOM_ASSIGNED` | 409 | Ngựa chưa có Groom phụ trách vào ngày tập |
| `CANCEL_REQUEST_EXISTS` | 409 | Buổi đã có yêu cầu huỷ đang chờ |
| `CANCEL_REQUEST_CLOSED` | 409 | Duyệt/từ chối yêu cầu đã xử lý hoặc hết hiệu lực |
| `SESSION_STARTED` | 409 | Ca của buổi đã bắt đầu (gửi hoặc duyệt yêu cầu huỷ) |
| `SESSION_NOT_CANCELABLE` | 409 | Buổi không còn Đã lên lịch/Tạm chặn |

### Tự động huỷ (hiển thị "Hệ thống")
- Ngựa bị khoá huấn luyện: huỷ buổi Vừa/Nặng sắp tới; nếu ngựa **Chấn thương hoặc Cách ly** thì huỷ cả buổi **Nhẹ**. Ngựa khác trong ca vẫn tập.
- **Đổi Head Trainer phụ trách** (một ngựa, hoặc chuyển hàng loạt khi vô hiệu hoá HLV): buổi Đã lên lịch/Tạm chặn từ hôm nay của ngựa bị huỷ, ca được trả, HLV mới nhận thông báo để đặt lại. Buổi Đang tập/Đã tập giữ nguyên.
- Đóng giáo án: huỷ buổi sau hôm nay, ghi người đóng làm người huỷ.

### Cảnh báo (không chặn)
`warnings` có thêm dòng khi ca tập trùng ca khám định kỳ của khu chuồng của ngựa; buổi vẫn được lưu.

### Vận hành
JVM chạy `-Duser.timezone=Asia/Ho_Chi_Minh` (Dockerfile đã đặt). Chạy `database/mysql/V14__training_shift_booking.sql` (cột `shift`, `canceled_by`, `canceled_at`, bảng `training_shift_slots`); DB đang dùng `ddl-auto=update` tự có.

## Flow 02 · Sửa lỗi Flow 2 và đánh giá kèm video (change `flow2-backend-fixes-and-video-upload`)

Không có thay đổi phá vỡ: JSON `evaluate` cũ vẫn dùng được. Không cần migration.

### `POST /api/training-sessions/{id}/evaluate` (HLV phụ trách)
Chọn hành vi theo `Content-Type`:
- `application/json`: như cũ (`rating`, `comment`, `videoUrls` là link http/https, tối đa 10).
- `multipart/form-data`: `rating` (bắt buộc, 1-5), `comment` (tuỳ chọn, ≤ 1000 ký tự), `videos` (1-10 file, gửi lặp lại part tên `videos`).
```bash
curl -X POST "$API/api/training-sessions/123/evaluate" -H "Authorization: Bearer $TOKEN" \
  -F rating=5 -F "comment=Chạy đều" -F "videos=@a.mp4;type=video/mp4" -F "videos=@b.webm;type=video/webm"
```
- Video: MP4, WebM, MOV; BE kiểm tra cả nội dung thật. Tên file lưu trên Cloudinary do server tạo (UUID); `videoUrls` là URL `https://` tuyệt đối, đúng thứ tự gửi, mở thẳng trên tab mới, không cần header Authorization. Cùng URL ở phản hồi evaluate và `GET /api/training-sessions/{id}`.
- Nguyên tử: một file lỗi thì không file nào được lưu, buổi chưa bị đánh dấu đã đánh giá, HLV gửi lại được trong hạn 48 giờ.
- Chủ ngựa chỉ thấy `videoUrls` khi `evaluatedAt != null` và là chủ của ngựa đó (chủ khác: 403).
- Lỗi: `400` (rating sai, nhận xét dài, 0 hoặc >10 file, file rỗng, đã đánh giá, quá 48 giờ, chưa `DONE`), `403` (không phải HLV phụ trách; kiểm tra trước khi lưu file), `413` (file quá `maxVideoFileBytes`), `415` (không phải MP4/WebM/MOV hoặc nội dung không khớp), `502` (Cloudinary lỗi), `503` (chưa cấu hình Cloudinary). Dùng `GET /api/upload-limits` để FE kiểm tra trước khi gửi.

### Mã lỗi và luật mới
| API | Điều kiện | Lỗi |
|---|---|---|
| `POST /api/training-plans` | `startDate` trước hôm nay (giờ VN) | `400` |
| `POST /api/training-sessions/{id}/complete` | ngựa `INJURED`/`QUARANTINE` (mọi cường độ) | `409`; hủy buổi với lý do sức khỏe |
| `POST /api/training-sessions/{id}/cancel` | buổi Vừa/Nặng `IN_PROGRESS` hoặc đã đến ngày tập khi ngựa `MONITORING` | được hủy (kèm lý do); buổi Nhẹ vẫn `409 TRAINING_DAY_LOCKED` |
| `POST /api/training-sessions/{id}/vital-signs` | buổi đã có sinh hiệu | `409`, `code = VITALS_ALREADY_RECORDED` |
| `POST .../vital-signs` | `speedKmh` ngoài (0, 90], `weightKg` ngoài (0, 1500] | `400` |

### Yêu cầu huỷ buổi tập của Groom
Groom được giao báo ngựa có vấn đề và xin huỷ; Head Trainer phụ trách xử lý.

| API | Quyền | Mô tả |
|---|---|---|
| `POST /api/training-sessions/{id}/cancel-requests` body `{ "reason": "..." }` | Groom đang được giao buổi | Tạo yêu cầu (201). Buổi phải `PLANNED`/`BLOCKED`, ca chưa bắt đầu (kể cả trong ngày tập), mỗi buổi 1 yêu cầu `PENDING`. HLV phụ trách, bác sĩ phụ trách và Manager nhận thông báo |
| `GET /api/training-session-cancel-requests?status=` | HLV (ngựa mình), Manager (tất cả), Groom (của mình) | Danh sách, mới nhất trước. `status`: `PENDING`, `APPROVED`, `REJECTED`, `EXPIRED` |
| `POST /api/training-session-cancel-requests/{id}/approve` body `{ "note": "..." }` (tuỳ chọn) | HLV phụ trách | Huỷ buổi (không áp chặn `TRAINING_DAY_LOCKED`, miễn ca chưa bắt đầu), đóng yêu cầu `APPROVED`, báo Groom |
| `POST /api/training-session-cancel-requests/{id}/reject` body `{ "reason": "..." }` | HLV phụ trách | Từ chối (bắt buộc lý do), buổi giữ nguyên, báo Groom; Groom gửi lại được |

- Yêu cầu tự chuyển `EXPIRED` khi buổi bắt đầu, bị huỷ (kể cả HLV huỷ trực tiếp) hoặc bị đánh dấu Bỏ lỡ.
- Response: `id, sessionId, sessionDate, shift, sessionStatus, horseId, horseCode, horseName, groomId, groomName, reason, status, statusLabel, createdAt, handledByName, handledAt, handleNote`.
- FE: bỏ ô chọn/đổi Groom của HLV; thêm nút "Báo vấn đề / xin huỷ" cho Groom và danh sách xử lý cho HLV.

### Cấu hình triển khai
- `UPLOAD_MAX_VIDEO_BYTES` (byte mỗi video, mặc định 104857600).
- `UPLOAD_MAX_REQUEST_SIZE` cần đủ cho 10 video (ví dụ 1100MB) hoặc để `-1`; phải lớn hơn `UPLOAD_MAX_FILE_SIZE` nếu cả hai được đặt.
- Giới hạn Spring multipart chung (`UPLOAD_MAX_FILE_SIZE`, `UPLOAD_MAX_REQUEST_SIZE`) áp dụng trước giới hạn video: nếu đặt nhỏ hơn `maxVideoFileBytes` thì video bị `413` dù `/api/upload-limits` báo số lớn hơn.
- MOV cũ không có `ftyp` hoặc file gửi với Content-Type rỗng/`application/octet-stream` bị `415`.
- Cloudinary: `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`; key cần quyền upload video và thư mục `rtms/training/videos`. Gói miễn phí giới hạn video 100 MB.

## Lịch cá nhân bác sĩ

- `GET /api/vet-shifts/timetable?weekOf=2026-12-16` trả về lịch của bác sĩ đăng nhập. Manager thêm `&vetId=<id>` để chọn một bác sĩ. Dùng ID người dùng thực tế.
- `patients` là ngựa đang cần theo dõi do bác sĩ phụ trách. `slots` gồm 14 ca từ thứ Hai đến Chủ nhật, mỗi ca có `date`, `shift`, `start`, `end`, `onDuty`, `emergencyOnly` và `tasks`. Mỗi task có `type`, `label`, `sourceId`, `horse` và `status`. Ca rỗng nghĩa là chưa có nhiệm vụ. Giờ Việt Nam.
- `ALERT_DUTY` và `ADMISSION_DUTY` là trách nhiệm trực. `INCIDENT` và `ADMISSION` là báo cáo và hồ sơ thực tế. Chủ nhật chỉ trực cấp cứu. `ROUND` là vòng khám theo khu.
- `patients` và `PRIMARY_CARE` chỉ dùng cho lịch chuyên môn theo chu kỳ `INTERVAL`. Dùng nhãn “Cần theo dõi” và trạng thái checklist trong ngày. Ngựa khỏe vẫn có thể có phiếu tiêm hoặc việc phát sinh. Đọc tất cả `slots[].tasks` kể cả khi `patients` rỗng. Lịch dự phòng và tái khám chọn ca không trực, ưu tiên sáng, chuyển sang chiều nếu trực sáng. Nếu hết ca, hiển thị `needsRescheduling`.
- Trong khung 08:00–12:00 và 13:00–17:00, ưu tiên bác sĩ phụ trách ngựa đang trực, sau đó chọn bác sĩ trực khả dụng có ID nhỏ nhất. Khi nhận xử lý, kiểm tra lại ca hiện tại. Người đã nhận được hoàn tất vụ việc. Nếu không có bác sĩ trực khả dụng, chỉ báo cho Manager. API kiểm tra lại người trực khi nhận hoặc đóng trực tiếp sự cố OPEN và trả 403 nếu không đúng người hoặc không có ai trực. Báo cáo có thêm `dutyVetId`, `dutyVetName`.

### Bàn giao sau sự cố Groom

Chủ nhật, cả hai ca chỉ nhận cảnh báo Groom. Bác sĩ đã tiếp nhận có quyền khám và kê đơn. Nếu bác sĩ khám khác bác sĩ phụ trách, khi lưu bệnh án thành công, hệ thống thông báo tình trạng, chẩn đoán, thông tin có đơn thuốc và ngày tái khám (nếu có) cho bác sĩ phụ trách. Liên kết thông báo mở sự cố gốc. Người khám được lưu trên bệnh án và đơn thuốc, phân công ngựa giữ nguyên.

Lịch của bác sĩ phụ trách có mục `FOLLOW_UP` với `sourceId` là ID bệnh án khi ngựa cần theo dõi tiếp. Ngày tái khám không có ca chăm sóc phù hợp được đưa vào `needsRescheduling`. Khi chưa hẹn ngày, lịch gợi ý ca chăm sóc tiếp theo. Bác sĩ tự khám ngựa phụ trách không nhận thêm thông báo bàn giao.

### Lịch cá nhân Groom

- `GET /api/groom-shifts/timetable?weekOf=2026-12-16` lấy tuần chứa ngày chọn. Groom chỉ xem lịch của mình. Manager thêm `&groomId=<id>`.
- Kết quả chứa `groomId`, `groomName`, `monday` và 7 phần tử `days`. Mỗi ngày gồm `date`, `onLeave`, `horses` và `tasks`. Ngựa có `name`, `code`, `stall` và `covering`. Danh sách ngựa tính theo phân công và người thay từng ngày.
- Nhiệm vụ có `type`, `label`, `horse`, `time`, `end`, `sourceId` và `status`. Với TRAINING, dùng ID buổi tập và giờ bắt đầu/kết thúc. Với phiếu chăm sóc, time là hạn thực hiện. Giá trị null nghĩa là chưa có giờ. Công việc có phiếu vẫn hiện nếu trùng ngày nghỉ để đối chiếu bàn giao.
- `PROJECTED` là việc dự kiến, không có ID để xác nhận. Hiển thị một việc `OBSERVATION` mỗi ngày cho từng ngựa, gợi ý lúc 07:00. Trạng thái gồm `PROJECTED`, `PENDING`, `DONE`, `MISSED`. Mở biểu mẫu từ `GET /api/groom/daily-health-checks`. Các ngày tương lai có dự kiến dọn chuồng, bữa ăn theo khẩu phần, liều thuốc theo đơn. API chỉ đọc, phiếu thực tế do chức năng chăm sóc sinh.
- Trong lịch bác sĩ, `VACCINATION` ghi tên ngựa và ID phiếu, hiển thị theo ca chăm sóc ngày đến hạn. Phiếu không có ca phù hợp nằm trong `needsRescheduling`.

### Phiếu chuyên môn của bác sĩ khi theo dõi chấn thương

Phiếu này tách biệt với [phiếu sức khỏe hằng ngày do Groom ghi](FE_FLOW_03.md#phiếu-sức-khỏe-hằng-ngày-và-tái-khám).

Bác sĩ xem `GET /api/horses/{id}/injury-checks?weekOf=2026-12-16`. Trường `days` là danh sách ngày cần theo dõi trong đợt hiện tại. `history` lưu các phiếu của tuần đã chọn, kể cả sau khi mở khóa. Lịch bác sĩ phụ trách trả về `dailyChecks` riêng, gồm ngày, ngựa, mã phiếu mới nhất, kết luận và trạng thái. Hiển thị cả Chủ nhật để theo dõi liên tục, không tạo ca khám định kỳ hay tiêm phòng.

- `DUE` cần kiểm tra hôm nay, `MISSED` đã qua ngày mà không có phiếu, `UPCOMING` dự kiến, `DONE` đã ghi nhận. DONE chưa có nghĩa là đủ điều kiện tập lại.
- Chỉ bác sĩ phụ trách được lập mẫu, ghi phiếu, ghi bổ sung, tái khám và mở khóa. Chưa phân công bác sĩ phụ trách thì trả 403. Ca trực chỉ quyết định người nhận sự cố. GET /api/treatment/queue chỉ trả ngựa của bác sĩ đăng nhập.
- `POST /api/horses/{id}/injury-checks` chỉ chấp nhận ca DUE từ 08:00 đến trước 12:00 và 13:00 đến trước 17:00 theo giờ Việt Nam, trừ Chủ nhật. Có thể gửi thêm `checkDate=YYYY-MM-DD&shift=MORNING|AFTERNOON`. Nếu ngày không xuất hiện trong days, ca đã xong hoặc hết hạn, không mở nút ghi phiếu thường. Khi gặp 409, tải lại lịch.
- `POST /api/horses/{id}/injury-checks/supplements?checkDate=YYYY-MM-DD&shift=MORNING` dùng cùng body như phiếu thường. Gửi thêm `planId` nếu ca có mẫu. Chỉ nhận ca đã qua thuộc ngày theo dõi bị bỏ sót của đợt hiện tại. Ca có mẫu phải có trạng thái MISSED. Không ghi trùng hoặc ghi trước ca. Với lịch không chia ca, bác sĩ chọn ca thực tế và chỉ bổ sung khi ngày còn thiếu phiếu.
- Nhóm phiếu theo `history[].checkDate` và `shift`, không theo ngày nhập `checkedAt`. Cờ `supplemental` phân biệt phiếu ghi bổ sung. Phiếu này không thay thế kiểm tra hiện tại khi gỡ khóa. `days[].shift` là ca cố định nếu có, `days[].shifts` chứa mẫu từng ca. Khi triển khai thủ công, chạy V23__injury_check_supplements.sql trước.
- API hoàn thành chăm sóc dự phòng và tái khám từ chối lịch chưa đến hạn. Lịch quá hạn ghi nhận thời điểm thực hiện thực tế khi xác nhận.

```json
{
  "appetite": "NORMAL",
  "behavior": "NORMAL",
  "injurySite": "ABNORMAL",
  "discomfort": "ABNORMAL",
  "mobility": "NOT_ASSESSED",
  "decision": "CONTINUE_MONITORING",
  "note": "Tiếp tục theo dõi. Chưa đánh giá vận động."
}
```

Năm mục mặc định gồm ăn uống, hành vi, vùng chấn thương, dấu hiệu đau hoặc khó chịu và vận động. Khi theo dõi thường ngày có thể chỉ gửi các mục phù hợp. Mục mặc định không gửi được lưu là NOT_ASSESSED. Mỗi mục dùng NORMAL, ABNORMAL hoặc NOT_ASSESSED. Ghi chú bắt buộc, tối đa 1000 ký tự. Bác sĩ chọn CONTINUE_MONITORING, REQUEST_REVIEW hoặc READY_FOR_CLEARANCE. Chỉ cho phép đề nghị mở khóa khi cả năm mục mặc định và mọi mục bổ sung trên phiếu đều NORMAL. REQUEST_REVIEW chỉ ghi nhận đề nghị, không tự đặt lịch tái khám.

Khi gỡ khóa, backend kiểm tra phiếu mới nhất hôm nay thuộc đúng đợt khóa và không có lần khám mới hơn kết luận ngựa còn bệnh. Phiếu này xác nhận luôn hồi phục. Các ngày bỏ sót được đánh dấu để bác sĩ xem xét. API không tự gỡ khóa. Ngày mới cần phiếu mới nếu ngựa vẫn khóa.

#### Tùy chỉnh theo từng ngựa và từng ngày

Gửi một phiếu hoàn chỉnh cho mỗi lần đánh giá. Dùng lại POST hiện tại. Có thể thêm, bỏ, đổi tên, sắp xếp lại mục riêng trong `items`. Mỗi lần lưu tạo phiên bản mới, không thay đổi lịch sử. Không tự sao chép kết quả hôm trước. Khi muốn dùng lại danh sách, lấy `history[0].answers.items` từ tuần có phiếu gần nhất, chỉ sao chép nhãn và yêu cầu nhập kết quả mới.

```json
{
  "appetite": "NORMAL",
  "items": [
    {"label": "Tình trạng băng chân trái", "finding": "NORMAL", "note": "Băng khô"},
    {"label": "Dáng đứng", "finding": "NOT_ASSESSED"}
  ],
  "decision": "CONTINUE_MONITORING",
  "note": "Theo dõi chân trái"
}
```

Cần ít nhất một mục mặc định hoặc một mục riêng. Tối đa 30 mục riêng, mỗi nhãn tối đa 120 ký tự, không trùng nhau sau khi chuẩn hóa khoảng trắng và chữ hoa/thường. Ghi chú từng mục tối đa 500 ký tự. Phiếu cũ không có items vẫn đọc được. Chạy migration V19 sau V18 nếu dùng SQL thủ công.

### Chức năng theo quyền VETERINARIAN

| Nhóm | Thao tác | API chính |
|---|---|---|
| Lịch | Xem ca trực, lịch cá nhân và checklist từng ngày | `/api/vet-shifts`, `/api/vet-shifts/timetable` |
| Hồ sơ ngựa | Xem thông tin, bệnh sử, giấy tờ theo quyền | `/api/horses/{id}`, `/api/horses/{id}/medical-history`, `/api/horses/{id}/documents` |
| Nhập chuồng | Xem hàng đợi, hồ sơ được giao, lập phiếu khám và kết luận | `/api/admissions/exam-queue`, `/api/admissions/{id}/exam`, `/api/admissions/{id}/exam-decision` |
| Định kỳ | Xem lịch, nhắc việc, khám và xem lịch sử | `/api/routine-exams/schedule`, `/api/routine-exams/reminders`, `/api/horses/{id}/routine-exams` |
| Dự phòng | Xem, đặt, sửa, hoàn tất, hủy lịch tiêm, tẩy giun, kiểm tra móng | `/api/preventive-care` |
| Sự cố | Đọc cảnh báo Groom, tiếp nhận, khám, kê đơn, đóng và phản hồi | `/api/incidents`, `/api/incidents/{id}/exam` |
| Điều trị | Bản đồ sức khỏe, danh sách theo dõi, vị trí chấn thương, tái khám, kê đơn, lịch sử | `/api/treatment/health-map`, `/api/treatment/queue`, `/api/horses/{id}/treatment-exams` |
| Bệnh án | Chỉnh sửa theo quyền, bổ sung ghi chú | `/api/medical-records/{id}`, `/api/medical-records/{id}/notes` |
| Theo dõi | Ghi checklist tùy chỉnh, xem phiên bản và ngày bỏ sót | `/api/horses/{id}/injury-checks` |
| Huấn luyện | Đặt khóa, xem lịch sử, mở khóa khi đủ điều kiện | `/api/horses/{horseId}/training-lock` |
| Dinh dưỡng | Xem khẩu phần, duyệt hoặc trả lại đề xuất | `/api/diet-plans`, `/api/horses/{horseId}/diet` |
| Chăm sóc | Xem việc theo ngày, tạo việc bổ sung, xem nhật ký | `/api/care-tasks`, `/api/horses/{horseId}/care-log` |
| Chỉ số | Xem buổi chờ nhập, ghi chỉ số sinh tồn, xem và xử lý cảnh báo | `/api/training-sessions/pending-vitals`, `/api/training-sessions/{sessionId}/vital-signs`, `/api/threshold-alerts` |
| Theo dõi tập luyện | Xem giáo án, mẫu, ngựa thiếu giáo án, buổi tập, tổng quan, thể lực và báo cáo tuần | `/api/training-plans`, `/api/training-templates`, `/api/training-sessions`, `/api/training/dashboard`, `/api/horses/{id}/fitness`, `/api/horses/{id}/weekly-report` |
| Kho thuốc | Xem danh mục, tồn kho, gửi và xem yêu cầu của mình | `/api/supplies`, `/api/supplies/stocks`, `/api/supply-requests` |
| Đua | Xem giải, hồ sơ đăng ký và lịch sử đua | `/api/races`, `/api/race-entries`, `/api/horses/{horseId}/race-history` |
| Tài khoản | Đăng nhập, đăng xuất, xem hồ sơ, đổi mật khẩu, xem và đánh dấu thông báo đã đọc | `/api/auth`, `/api/notifications` |

Quyền theo vai trò còn chịu kiểm tra theo hồ sơ, phân công và trạng thái xử lý trong service. Manager xếp ca trực. Bác sĩ chỉ xem lịch cá nhân.

### Mẫu checklist theo bệnh án, giai đoạn và ca

`POST /api/horses/{id}/injury-checks/plans` tạo phiên bản mới trong đợt theo dõi hiện tại. Chỉ bác sĩ có quyền ghi checklist mới được tạo mẫu. Hệ thống lấy bệnh án gắn với khóa đang mở gần nhất. Nếu chưa có khóa, dùng bệnh án sự cố mới nhất, hoặc bệnh án gần nhất khi chưa có sự cố.

Ví dụ minh họa dữ liệu, ngày bắt đầu phải từ hôm nay theo giờ Việt Nam.

```json
{
  "stage": "Theo dõi ban đầu",
  "shift": "MORNING",
  "effectiveFrom": "2026-12-17",
  "labels": ["Tình trạng băng chân trái", "Thay đổi so với lần khám trước"]
}
```

- `stage` do bác sĩ đặt, tối đa 100 ký tự. `labels` chứa tối đa 30 tên mục bổ sung theo thứ tự hiển thị. Mỗi tên tối đa 120 ký tự, không được trùng. Gửi danh sách rỗng để dừng mẫu từ ngày chọn và dùng lại phiếu tự do cho ca đó.
- Mẫu MORNING và AFTERNOON độc lập. Muốn đổi cả hai ca, lưu hai phiên bản. Với mỗi ca, lấy ngày hiệu lực gần nhất không sau ngày xem, sau đó lấy phiên bản có ID lớn nhất nếu cùng ngày. Phiên bản đã hẹn cho ngày tương lai vẫn có hiệu lực khi đến ngày. Không sửa ngược ca đã qua.
- GET lịch tuần trả `dailyChecks[].shifts[]`. GET checklist theo tuần trả `days[].shifts[]`. Mỗi phần tử có `template`, `status`, `checkId`. Dùng `template.labels` tạo các dòng trống. Không sao chép kết quả y tế của ca trước. Đọc `history[].template` để xem đúng phiên bản đã sử dụng.
- Gửi `POST /api/horses/{id}/injury-checks?planId={template.id}` với body theo cấu trúc Form. Mỗi nhãn trong mẫu phải xuất hiện một lần ở `items[].label`, có thể bổ sung mục phát sinh. Cho phép ghi NOT_ASSESSED nếu chưa đánh giá. ID cũ, khác ca hay khác ngựa trả 409. Khi không gửi planId, backend tự chọn mẫu hiện hành và vẫn kiểm tra các mục bắt buộc.
- Đổi mẫu không mở lại ca đã hoàn thành. Khi cần thay đổi sau khi đã ghi, chọn ca tiếp theo.
- Nếu quản lý schema thủ công, áp dụng V20 sau V18 và V19 trước khi chạy backend.

### Ưu tiên lịch tái khám trên thời khóa biểu bác sĩ

Khi bác sĩ xác nhận hồi phục hoặc gỡ khóa tập thành công bằng phiếu xác nhận hồi phục, BE xóa `followUpDate` của lịch hẹn còn hiệu lực trong đợt điều trị. Chẩn đoán, đơn thuốc và các phiếu đã ghi vẫn được giữ. Chỉ đặt khóa tập không hủy lịch.

Sau khi lưu thành công, tải lại bệnh án, `GET /api/horses/{id}/monitoring-plan` và thời khóa biểu. Với `WAITING_UNLOCK` hoặc `CLOSED`, ẩn lịch tái khám và nhắc quá hạn. Không lấy ngày hẹn từ phiếu cũ để dựng lại lịch. Nếu thao tác thất bại, giữ nguyên lịch hiện tại.


Nếu bệnh án điều trị mới nhất (INCIDENT hoặc FOLLOW_UP) có followUpDate, không hiển thị ngựa đó ở “Theo dõi điều trị hằng ngày”. Backend bỏ ngựa này khỏi patients, dailyChecks và các thẻ PRIMARY_CARE. Lịch FOLLOW_UP vẫn hiển thị theo ngày hẹn hoặc trong needsRescheduling nếu chưa có ca phù hợp. Nếu dailyChecks rỗng, ẩn cả tiêu đề và danh sách. Khi tái khám mà cần theo dõi thêm phải đặt ngày mới. Groom duy trì phiếu hằng ngày, kể cả khi quá hẹn. Lịch sử, checklist trong hồ sơ điều trị và kiểm tra điều kiện mở khóa vẫn giữ nguyên.

## Kế hoạch theo dõi theo từng bệnh án

Khi gọi `POST /api/incidents/{id}/exam` hoặc `POST /api/horses/{id}/treatment-exams`, thêm trường `monitoring` vào dữ liệu khám. Ví dụ dưới đây minh họa riêng phần lịch.

```json
{
  "monitoring": {
    "mode": "INTERVAL",
    "startDate": "2030-02-11",
    "endDate": "2030-02-15",
    "intervalDays": 2,
    "shiftType": "MORNING",
    "stage": "Phục hồi",
    "note": "Ghi nhận thay đổi so với lần kiểm tra trước"
  }
}
```

| mode | Dữ liệu và cách hiển thị |
|---|---|
| DAILY | Dữ liệu theo dõi cũ. Không tạo lịch DAILY mới cho bác sĩ. Dùng phiếu Groom mỗi ngày và hẹn tái khám bằng APPOINTMENT. |
| INTERVAL | Lịch chuyên môn riêng cho ca chưa có hẹn tái khám. Gửi startDate, endDate, shiftType và intervalDays nguyên từ 2. Không thay thế phiếu Groom. |
| APPOINTMENT | Gửi followUpDate ở cấp ngoài monitoring. Chỉ hiện FOLLOW_UP vào ngày hẹn, có thể chọn ca. |
| NONE | Dành cho ngựa không cần theo dõi hoặc đã được xác nhận hồi phục. |

Không bắt đầu hoặc hẹn vào Chủ nhật. Lịch lặp bỏ qua Chủ nhật và giữ nguyên chu kỳ. Phiếu khám mới thay thế lịch hiện hành. Với ca theo dõi của Groom, gửi followUpDate kể cả khi bỏ trường monitoring. Chủ nhật Groom vẫn ghi phiếu.

Đọc `GET /api/horses/{id}/monitoring-plan` để lấy kế hoạch hiện hành và status. Dùng dailyChecks theo ngày và ca do máy chủ trả về. Không tự tạo thêm lịch theo danh sách ngựa. Kiểm tra needsRescheduling nếu không xếp được ca.

| status | Hành động trên giao diện |
|---|---|
| SCHEDULED, ACTIVE, DUE | Hiện lịch sắp tới, đang theo dõi hoặc đến ngày tái khám. |
| REVIEW_REQUIRED | Đã qua ngày kết thúc. Mở phiếu tái khám để gia hạn, đổi giai đoạn, hẹn ngày hoặc xác nhận khỏi bệnh. |
| OVERDUE | Giữ ngày hẹn cũ và nhắc bác sĩ xử lý. |
| WAITING_UNLOCK | Đã xác nhận hồi phục, còn khóa tập. Kiểm tra điều kiện mở khóa thủ công. |
| CLOSED | Kết thúc theo dõi. |

Lịch tuần trả thêm `attention` cho REVIEW_REQUIRED, OVERDUE và WAITING_UNLOCK. Hiển thị riêng các mục này ngay cả khi không có lịch trong tuần. Hết đợt không tự mở khóa, hủy đơn thuốc hoặc kết thúc công việc của Groom.

## Manager · Cài đặt chăm sóc y tế

Chỉ CLUB_MANAGER được gọi `GET /api/settings/medical-care` và `PUT /api/settings/medical-care`. GET trả cấu hình trực tiếp. PUT thay toàn bộ cấu hình và trả giá trị đã lưu. Ví dụ dữ liệu khi Manager chọn chu kỳ theo ngày.

```json
{
  "vaccinationDays": 180,
  "dewormingDays": 90,
  "farrierDays": 42,
  "vaccinationRestDays": 3,
  "vaccinationMonitoringDays": 3,
  "reminderFirstDays": 7,
  "reminderLastDays": 1
}
```

- Ba chu kỳ đầu nhận 1–3650 ngày. Gửi null để trở về cấu hình tháng hoặc tuần. Luôn gửi đủ ba trường để tránh vô tình xóa tùy chỉnh. Các lịch đã tạo giữ nguyên ngày hẹn. Đơn có repeatEveryDays riêng tiếp tục dùng chu kỳ riêng.
- Hai khoảng sau tiêm nhận 0–3650 ngày, mặc định 0 (tắt). Ngày xác nhận tiêm là ngày thứ nhất. Phiếu trả restUntil và monitorUntil là ngày cuối cùng tính cả ngày đó. Ví dụ 3 ngày kể từ 18/12 thì nghỉ hết 20/12. Đổi cấu hình không thay đổi phiếu đã hoàn thành.
- Không cho tạo, sửa vào ngày nghỉ, bắt đầu hoặc xác nhận đã tập trong thời gian nghỉ. Các buổi đặt trước vẫn giữ trên lịch để HLV dời hoặc hủy. Khóa chấn thương độc lập.
- Hai mốc nhắc tính bằng số ngày trước hạn. Mốc đầu lớn hơn mốc cuối, tối đa 3650. Mốc cuối tối thiểu 0 (đúng ngày). Các thông báo đã gửi giữ nguyên cờ đã nhắc.
- Khi quản lý schema bằng SQL, áp dụng V24__vaccination_windows.sql trước khi chạy bản mới nếu hai cột chưa tồn tại.

### Chủ ngựa · Cập nhật sức khỏe ngựa

Khi bác sĩ lưu kết quả khám nhập chuồng hoặc khám sự cố với kết luận cần theo dõi, chấn thương hoặc cách ly, backend tạo thông báo trong ứng dụng cho chủ của ngựa đó. Khám định kỳ và tái khám chỉ thông báo khi trạng thái thay đổi sang một trong ba tình trạng trên. Sửa mức độ chấn thương cũng tạo thông báo. Báo cáo ban đầu của Groom và checklist hằng ngày không kích hoạt thông báo này.

- Đọc chuông qua `GET /api/notifications/unread-count`, mở danh sách qua `GET /api/notifications?page=0&size=20`.
- Hiển thị title, content, createdAt và read. Nội dung gồm tên ngựa, tình trạng, thông tin tạm dừng huấn luyện và ngày tái khám nếu có tại thời điểm lưu.
- Khi mở, gọi `POST /api/notifications/{id}/read`. Trường link trỏ đến `/owner/dossiers/{admissionId}` cho lần khám nhập chuồng hoặc `/horses/{horseId}` cho ngựa trong CLB. Không cần gọi API tạo thông báo từ FE.

## Thực phẩm bổ sung và cảnh báo ăn ít (Flow 04)

- Nhóm vật tư có thêm SUPPLEMENT (Thực phẩm bổ sung) bên cạnh FEED, MEDICINE, TOOL. Khẩu phần nhận món thuộc FEED hoặc SUPPLEMENT, món khác trả 400.
- Cảnh báo ăn ít chỉ tính món FEED. Bác sĩ nhận link /horses/{horseId}, HLV phụ trách ngựa nhận link /training/care?horse={horseId}.
- Ghi hao hụt quá tồn kho trả 409. Kiểm kê thuốc ngoài kho thuốc, hoặc món khác trong kho thuốc, trả 400 (số đếm 0 vẫn nhận).
- Khi quản lý schema bằng SQL, áp dụng V26__supplement_category.sql trước khi chạy bản mới.
