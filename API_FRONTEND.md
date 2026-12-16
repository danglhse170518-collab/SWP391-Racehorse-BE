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

### Chủ ngựa (`HORSE_OWNER`)

| Method | Endpoint | Mô tả | Request |
|---|---|---|---|
| `POST` | `/api/admissions` | Tạo hồ sơ nháp (`DRAFT`), trả `201` | `DossierRequest` |
| `PUT` | `/api/admissions/{id}` | Sửa hồ sơ khi đang `DRAFT` hoặc `RETURNED` | `DossierRequest` |
| `POST` | `/api/admissions/{id}/documents` | Upload giấy tờ (PDF, JPG, PNG; tối đa 10 MB) | `multipart/form-data`: query `docType` (mặc định `OTHER`) + part `file` |
| `DELETE` | `/api/admissions/{id}/documents/{docId}` | Xoá một file giấy tờ | — |
| `POST` | `/api/admissions/{id}/submit` | Nộp hoặc nộp lại bản bị trả. Cần hồ sơ cá nhân đầy đủ, ảnh ngựa và ít nhất một giấy tờ | — |
| `POST` | `/api/admissions/{id}/reschedule-request` | Xin đổi lịch đã hẹn trước khi đối chiếu giấy tờ hoặc ghi phiếu khám | `{"reason":"Tôi bận vào ngày hẹn"}` |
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

### Quản lý câu lạc bộ (`CLUB_MANAGER`)

| Method | Endpoint | Mô tả | Request |
|---|---|---|---|
| `GET` | `/api/admissions` | Hàng chờ duyệt (mặc định `SUBMITTED` + `SCHEDULED`) | Query: `status` (có thể truyền nhiều), `page=0`, `size=20` → `PageResponse<AdmissionResponse>` |
| `POST` | `/api/admissions/{id}/return` | Trả hồ sơ cho chủ ngựa bổ sung | `{ "reason": "..." }` |
| `POST` | `/api/admissions/{id}/schedule` | Hẹn ngày ngựa đến | `{ "arrivalDate": "2026-12-10", "shiftType": "MORNING" }` |
| `POST` | `/api/admissions/{id}/reschedule` | Đổi lịch trước khi đối chiếu hoặc khám. Đổi ngày hoặc buổi hẹn sẽ chấp thuận yêu cầu đang chờ của chủ ngựa. | `arrivalDate`, `shiftType`, `vetId` tùy chọn |
| `POST` | `/api/admissions/{id}/reschedule-request/decline` | Từ chối yêu cầu và giữ lịch hiện tại | `{"reason":"Các ca còn lại trong tuần đã kín"}` |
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

Chủ ngựa và quản lý thấy yêu cầu mới nhất trong `rescheduleRequest`, gồm `reason`, `requestedAt`, `status`, `resolvedAt` và `resolutionReason` nếu có. `PENDING` giữ nguyên lịch và ô chuồng. Chỉ cho gửi một yêu cầu đang chờ trên mỗi hồ sơ. Khi quản lý xử lý, trạng thái chuyển sang `APPROVED` hoặc `DECLINED` và chủ ngựa nhận thông báo. Yêu cầu chưa xử lý chuyển sang `CLOSED` nếu quản lý đối chiếu giấy tờ theo lịch hiện tại, hủy hoặc từ chối hồ sơ.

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
| `POST` | `/api/horses/{id}/submit` | `HORSE_OWNER` | Nộp hoặc nộp lại hồ sơ với cùng điều kiện và thông báo như API admissions |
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

Club Manager chọn khu chuồng, ngày bắt đầu, số tuần giữa hai đợt và ca khám từng ngày. Mỗi khu có một cấu hình, mỗi ngày có tối đa một ca khám cho khu đó. Ví dụ khám sáng thứ Hai và chiều thứ Năm, lặp hai tuần một lần.

```json
{
  "startDate": "2026-12-14",
  "intervalWeeks": 2,
  "shifts": {"MONDAY": "MORNING", "THURSDAY": "AFTERNOON"}
}
```

| Vai trò | API | Cách dùng |
|---|---|---|
| Club Manager | `GET /api/stable-areas` | Bỏ các khu có `medicineStore=true`. |
| Club Manager | `GET /api/routine-exams/plans` | Trả `today`, `plans` và `rounds` từ đầu tuần đến hết thứ Hai kế tiếp. Mỗi lượt có `areaId`, `areaName`, `scheduledFor`, `shiftType` và danh sách `onDuty` gồm mã, tên các bác sĩ trực. |
| Club Manager | `PUT /api/routine-exams/plans/{areaId}` | Tạo hoặc thay toàn bộ cấu hình bằng JSON trên. Dùng ngày hiện tại hoặc tương lai khi tạo. Khi sửa có thể giữ ngày bắt đầu cũ. |
| Club Manager | `DELETE /api/routine-exams/plans/{areaId}` | Dừng lặp. Gỡ các lượt từ hôm nay chưa có kết quả. Lượt đã ghi phiếu và lịch sử vẫn được giữ. |
| Bác sĩ | `GET /api/routine-exams/schedule` | Xem các ngựa cần khám ở khu thuộc đúng ca đang được giao. Chủ nhật xem được cả lịch thứ Hai hôm sau. Nhóm theo `areaId` và `scheduledFor`, hiện `shiftType`, `onDuty` và trạng thái `UPCOMING`, `DUE`, `OVERDUE` hoặc `COMPLETED`. |
| Bác sĩ | `GET /api/routine-exams/reminders` | Thông báo lịch còn thuộc ca của mình. Đánh dấu đã đọc qua `POST /api/notifications/{id}/read`. |

- `intervalWeeks` là số nguyên dương. Tuần bắt đầu từ thứ Hai. Nếu ngày áp dụng đã qua tất cả các ngày được chọn trong tuần, chu kỳ tính từ tuần sau. Nhận từ `MONDAY` đến `SATURDAY` với ca `MORNING` (08:00–12:00) hoặc `AFTERNOON` (13:00–17:00).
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
| POST /api/vet-shifts/generate-week?weekOf=2030-01-07 | Quản lý tự xếp ngày thứ Hai đến thứ Bảy, bỏ ngày lễ và giữ các ca đã có bác sĩ hoạt động. Mỗi buổi còn trống được bổ sung một bác sĩ. |
| POST /api/vet-shifts | Quản lý tạo lịch bằng JSON gồm vetId, shiftDate và shiftType. |
| PUT hoặc DELETE /api/vet-shifts/{id} | Quản lý cập nhật hoặc xóa ca. Body PUT giống POST. Nếu ca có hồ sơ khám chưa xong, hệ thống báo quản lý. |
| GET /api/club-holidays | Quản lý xem ngày nghỉ. |
| PUT hoặc DELETE /api/club-holidays/{date} | Quản lý lưu ngày nghỉ với JSON {"name":"Tên ngày lễ"} hoặc xóa ngày nghỉ. Phải dời hoặc xóa ca đã xếp trước khi lưu ngày nghỉ. |
| PUT /api/admissions/{id}/assigned-vet | Quản lý gửi {"vetId":42}. Người thay thế phải đang trực buổi hẹn. API chỉ cho đổi trước khi có phiếu khám. |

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

Báo cáo được gửi tới bác sĩ phụ trách đang hoạt động. Nếu không có, hệ thống gửi cho toàn bộ bác sĩ đang hoạt động. Nếu không có bác sĩ nhận, API trả 409. Khi tiếp nhận, bác sĩ chuyển báo cáo sang IN_PROGRESS và Groom nhận thông báo. Khi bác sĩ lưu bệnh án, hệ thống đóng báo cáo và gửi lại tình trạng, lưu ý, thông tin khóa tập và ngày tái khám nếu có.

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
  "followUpDate": "2030-02-10",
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

### Khóa tập và gỡ khóa

- Bác sĩ gửi POST /api/horses/{horseId}/training-lock với {"reason":"Nghi chấn thương"}. Hệ thống ghi nhận khóa, hủy buổi Vừa/Nặng từ hôm nay và giữ lịch Nhẹ. Kiểm tra sức khỏe vẫn áp dụng khi bắt đầu tập. Kết quả có canceledSessions, inProgressSessionIds và warnings. Trường blockedSessions luôn bằng 0 để tương thích.
- Buổi IN_PROGRESS được cảnh báo. HLV phụ trách có thể dừng và hủy buổi khi đang khóa. Buổi đã hủy không tự xếp lại.
- Tái khám với {"diagnosis":"Đã hồi phục","recovered":true}. Sau đó gửi POST /api/horses/{horseId}/training-lock/lift kèm reason. Phiếu mới nhất phải xác nhận hồi phục sau lần đặt khóa này. Nếu thiếu phiếu, API trả 409. HLV và chủ ngựa được thông báo sau khi gỡ.
- GET /api/horses/{horseId}/training-lock trả lịch sử và recoveryRecordId cho bác sĩ, quản lý, HLV và chủ của ngựa.

<a id="preventive-care"></a>
### Nhập chuồng và chăm sóc dự phòng

- POST /api/admissions/{id}/exam nhận thêm heartRateBpm, respiratoryRate, temperatureC và ba ngày lastVaccinationDate, lastDewormingDate, lastFarrierDate. Gửi đủ bộ ba chỉ số hoặc bỏ cả bộ nếu dùng client cũ. Phí khám nhập chuồng chỉ được ghi khi nhận ngựa. Khám định kỳ, khám sự cố và tái khám nhận examFee tùy chọn.
<<<<<<< HEAD
- Khi nhận ngựa, mỗi ngày chăm sóc đã biết tạo một lịch standardInterval. Tiêm phòng sau 6 tháng, tẩy giun sau 3 tháng và chăm sóc móng sau 6 tuần. Đọc từ care.vaccination_months, care.deworming_months và care.farrier_weeks trong system_settings.
- Bác sĩ tạo lịch qua POST /api/preventive-care với {"horseId":12,"type":"VACCINATION","schedule":{"dueDate":"2030-02-10","repeatEveryDays":90,"note":"Tiêm nhắc"}}. Có ba loại VACCINATION, DEWORMING và FARRIER. Bỏ repeatEveryDays để tạo lịch thủ công một lần.
- Bác sĩ và quản lý xem GET /api/preventive-care với horseId và status tùy chọn. Giao diện tô đỏ lịch có overdue bằng true. Bác sĩ sửa qua PUT /api/preventive-care/{id} với nội dung schedule, hoàn tất qua POST /api/preventive-care/{id}/complete hoặc hủy qua POST /api/preventive-care/{id}/cancel.
- Hệ thống nhắc lúc 07:00 giờ Việt Nam trước hạn 7 ngày và 1 ngày. Lịch đến hạn chưa được nhắc lần cuối sẽ được nhắc bù một lần. Người nhận là bác sĩ phụ trách hoặc nhóm bác sĩ đang hoạt động nếu chưa có bác sĩ phù hợp. Chu kỳ kế tiếp tính từ ngày thực hiện.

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
  "surface": "TURF", "intensity": "LIGHT", "groomId": 12 }
```
- **Bỏ** `startTime`, `endTime` (gửi lên sẽ bị bỏ qua). **Bắt buộc** `shift`: `MORNING` (08:00-12:00) hoặc `AFTERNOON` (13:00-17:00); thiếu thì `400` với `errors.shift`.
- Response vẫn trả `startTime`, `endTime` (suy từ ca; buổi cũ trả giờ đã lưu và `shift = null`), thêm `shift`, `canceledAt`, `canceledByName` ("Hệ thống" khi tự huỷ; `null` ở buổi huỷ trước đây).

### Luật cho FE chặn trước (BE vẫn kiểm tra)
- Không chọn **Chủ nhật** (`400`, ngày nghỉ). Chỉ đặt từ **ngày mai** theo giờ Việt Nam (`400` khi đặt cho hôm nay, bất kể giờ).
- **Sửa, dời, huỷ** được đến hết 23:59 hôm trước; từ 00:00 ngày tập: `409`, `code = TRAINING_DAY_LOCKED`. Ẩn nút sửa/huỷ từ ngày tập.
  Ngoại lệ: **huỷ** vẫn được khi ngựa bị khoá huấn luyện, Chấn thương hoặc Cách ly; **đổi Groom** vẫn được trong ngày khi buổi còn "Đã lên lịch".
- Mỗi ca: **một Head Trainer giữ ca** (người đặt đầu tiên), tối đa **3 ngựa** (cấu hình `training.max_horses_per_shift`). Huỷ buổi cuối thì ca được trả.

### Mã lỗi mới trong body lỗi
Body lỗi có thêm trường `code` (chỉ khi lỗi mang mã; lỗi thường không có trường này nên FE cũ không vỡ):

| `code` | HTTP | Khi nào |
| --- | --- | --- |
| `SHIFT_HELD` | 409 | Ca đã có Head Trainer khác giữ |
| `SHIFT_FULL` | 409 | Ca đã đủ 3 ngựa |
| `SHIFT_ALREADY_BOOKED_FOR_HORSE` | 409 | Ngựa đã có buổi trong ca này |
| `TRAINING_DAY_LOCKED` | 409 | Sửa/dời/huỷ từ ngày tập |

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
| `POST/PUT` buổi tập, `PUT /api/training-sessions/{id}/groom` | Groom đã có buổi cùng ngày và ca (bỏ qua `CANCELED`, `MISSED`, chính buổi đang sửa; `BLOCKED` vẫn chiếm) | `409`, `code = GROOM_ALREADY_BOOKED` |
| `PUT /api/training-sessions/{id}/groom` | buổi quá ngày (`sessionDate` < hôm nay) | `400` |
| `POST /api/training-sessions/{id}/complete` | ngựa `INJURED`/`QUARANTINE` (mọi cường độ) | `409`; hủy buổi với lý do sức khỏe |
| `POST /api/training-sessions/{id}/cancel` | buổi Vừa/Nặng `IN_PROGRESS` hoặc đã đến ngày tập khi ngựa `MONITORING` | được hủy (kèm lý do); buổi Nhẹ vẫn `409 TRAINING_DAY_LOCKED` |
| `POST /api/training-sessions/{id}/vital-signs` | buổi đã có sinh hiệu | `409`, `code = VITALS_ALREADY_RECORDED` |
| `POST .../vital-signs` | `speedKmh` ngoài (0, 90], `weightKg` ngoài (0, 1500] | `400` |

### Cấu hình triển khai
- `UPLOAD_MAX_VIDEO_BYTES` (byte mỗi video, mặc định 104857600).
- `UPLOAD_MAX_REQUEST_SIZE` cần đủ cho 10 video (ví dụ 1100MB) hoặc để `-1`; phải lớn hơn `UPLOAD_MAX_FILE_SIZE` nếu cả hai được đặt.
- Giới hạn Spring multipart chung (`UPLOAD_MAX_FILE_SIZE`, `UPLOAD_MAX_REQUEST_SIZE`) áp dụng trước giới hạn video: nếu đặt nhỏ hơn `maxVideoFileBytes` thì video bị `413` dù `/api/upload-limits` báo số lớn hơn.
- MOV cũ không có `ftyp` hoặc file gửi với Content-Type rỗng/`application/octet-stream` bị `415`.
- Cloudinary: `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`; key cần quyền upload video và thư mục `rtms/training/videos`. Gói miễn phí giới hạn video 100 MB.
=======
- Ba ngày trên là bệnh sử. Khi Club Manager xác nhận nhập chuồng thành công (`ADMITTED`), backend dùng `horse.admittedAt` theo giờ Việt Nam làm ngày 0. Đặt lịch hẹn, ghi phiếu khám, kết luận đạt hay giữ ô đều chưa tạo lịch. Chuyển ô sau đó không đặt lại bộ đếm.
- Lịch khám định kỳ theo khu và ca trực vẫn do quản lý cấu hình qua `/api/routine-exams`. Bộ đếm dưới đây do bác sĩ cấu hình một lần cho toàn trại.

#### 1. Mẫu chung của bác sĩ

Chỉ `VETERINARIAN` dùng được `GET /api/preventive-care/template` và `PUT /api/preventive-care/template`. GET trả `configured`, `templateId`, `createdAt`, `createdBy`, `hoofEveryDays` (luôn là 1), `dewormingEveryDays`, `availableVaccines` (mảng `{code,name}`) và `vaccines` (các loại đã bật). Danh mục gồm `TETANUS`, `EQUINE_FLU`, `EHV_1_4`, `RABIES` và `ENCEPHALITIS_WEST_NILE`. Dùng tên hiển thị từ API.

**Nếu `configured=false`**, hiển thị lời nhắc cấu hình trước khi nhận ngựa. Ngựa nhận lúc đó chỉ có lịch móng. Phản hồi `POST /api/admissions/{id}/admit` hoặc `POST /api/horses/{horseId}/approve` có cảnh báo trong `warnings`. Bác sĩ có thể tạo lịch thủ công cho ngựa này. Lần lưu mẫu đầu tiên cũng chỉ áp dụng cho những ngựa nhận sau đó.

PUT nhận **toàn bộ mẫu** và trả cấu trúc giống GET. Mỗi lần lưu sinh `templateId` mới. Ngựa đang có lịch vẫn theo phiên bản ban đầu kể cả các mũi nhắc, dù bác sĩ đổi chu kỳ hoặc tắt loại vắc-xin đó sau này. Ví dụ sau dùng số liệu giả để kiểm thử giao diện.

```json
{
  "dewormingEveryDays": 90,
  "vaccines": [
    {"vaccine": "TETANUS", "firstAfterDays": 6, "primaryDoses": 2, "doseIntervalDays": 28, "boosterEveryDays": 360},
    {"vaccine": "RABIES", "firstAfterDays": 15, "primaryDoses": 1, "boosterEveryDays": 300}
  ]
}
```

| Trường | Quy tắc |
|---|---|
| `vaccines` | Bắt buộc. Mỗi mã xuất hiện tối đa một lần. Bỏ loại tắt khỏi mảng. Gửi `[]` để tắt toàn bộ vắc-xin. |
| `firstAfterDays` | Số ngày từ ngày nhập chuồng tới mũi đầu của riêng loại này. |
| `primaryDoses` | Số mũi cơ bản, số nguyên dương. |
| `doseIntervalDays` | Khoảng cách giữa các mũi cơ bản. Bắt buộc khi có từ hai mũi. Bỏ trống khi chỉ có một mũi. |
| `boosterEveryDays` | Chu kỳ nhắc sau khi hoàn tất mũi cơ bản cuối cùng và sau từng mũi nhắc. |
| `dewormingEveryDays` | Chu kỳ tẩy giun. Lần đầu tính từ ngày nhập chuồng, các lần sau từ ngày thực hiện. |

Tất cả số ngày là số nguyên từ 1 đến 3650. Dữ liệu sai trả `400`. Chỉ sinh một lịch đang chờ cho mỗi loại đã bật. Sau mỗi lần hoàn tất, lấy ngày `completedAt` theo giờ Việt Nam cộng số ngày của bước tiếp theo. Lịch tiêm và tẩy giun tự động có `nominalDueDate` là ngày tính được và `dueDate` là ngày thực hiện dự kiến sau khi chuyển Chủ nhật về thứ Bảy. Ví dụ nhập ngày 07/12/2026, cộng 6 ngày được Chủ nhật 13/12, nên lịch hiển thị thứ Bảy 12/12. Nếu thực hiện vào 14/12 thì khoảng cách tiếp theo bắt đầu từ 14/12.

#### 2. Bảng theo dõi và lịch từng ngựa

`GET /api/preventive-care/monitoring` chỉ dành cho bác sĩ. Kết quả gồm `today` và `areas[]`. Mỗi khu có `areaId`, `areaName`, `horseCount` và `horses[]`. Chỉ lấy ngựa đang ở ô hoạt động trong khu nuôi, kể cả ngựa chưa có lịch. Sắp xếp theo tên khu và mã ô. Ví dụ một phần tử `horses[]` vào ngày 12/12/2026 khi ngựa đã hoàn tất các lần kiểm tra móng trước đó.

```json
{
  "horseId": 12, "horseCode": "H012", "horseName": "Mây",
  "stallId": 3, "stallCode": "A-03", "healthStatus": "ELIGIBLE",
  "admittedAt": "2026-12-07", "daysSinceAdmission": 5,
  "scheduledCount": 4, "overdueCount": 0, "nextDueDate": "2026-12-12", "daysRemaining": 0
}
```

`scheduledCount` gồm tất cả lịch đang chờ, kể cả quá hạn. `nextDueDate` là hạn sớm nhất trong số đó. `daysRemaining` âm khi quá hạn, 0 khi đến hạn hôm nay, dương khi còn ngày, `null` khi không có lịch chờ. `daysSinceAdmission` có thể là `null` nếu hồ sơ cũ thiếu ngày nhập.

Khi chọn ngựa, gọi `GET /api/preventive-care?horseId=12&status=SCHEDULED`. Bác sĩ và quản lý có thể xem API danh sách này. Bỏ `status` để xem cả lịch sử, hoặc lọc `COMPLETED`, `CANCELED`. Mảng sắp xếp theo `dueDate` rồi `id`. Ví dụ một phần tử.

```json
{
  "id": 51, "horseId": 12, "horseName": "Mây", "type": "VACCINATION",
  "status": "SCHEDULED", "templateId": 7, "vaccine": "TETANUS", "vaccineName": "Uốn ván",
  "doseNumber": 1, "primaryDoses": 2, "booster": false, "nextIntervalDays": 28, "dailyHoof": false,
  "nominalDueDate": "2026-12-13", "dueDate": "2026-12-12", "daysRemaining": 0,
  "overdue": false, "standardInterval": true, "repeatEveryDays": null, "note": null,
  "completedAt": null, "completedBy": null, "nextScheduleId": null
}
```

- `doseNumber` đếm liên tục từ 1. Với `booster=true`, số thứ tự mũi nhắc bằng `doseNumber - primaryDoses`. Với lịch theo mẫu, `nextIntervalDays` là số ngày từ lúc thực hiện đến hạn lý thuyết của lần kế tiếp, theo đúng phiên bản gắn với ngựa. Lịch thủ công và lịch cũ có thể thiếu thông tin mũi và vắc-xin.
- `FARRIER` kèm `dailyHoof=true` là việc kiểm tra móng từng ngày, kể cả Chủ nhật. Tạo lần đầu ngay khi nhận ngựa. Lúc 00:00 giờ Việt Nam và khi khởi động lại, backend tạo việc còn thiếu cho hôm nay dù hôm qua chưa hoàn tất. Không tạo lại việc đã hoàn tất hoặc hủy trong ngày.
- `standardInterval=true` có thể là lịch chuẩn cũ. Dùng `templateId` để nhận biết tiêm và tẩy giun theo mẫu, `dailyHoof` để nhận biết lịch móng hằng ngày. Lịch đã có trước nâng cấp tiếp tục theo quy tắc cũ.

#### 3. Thao tác của bác sĩ

| Thao tác | API và kết quả |
|---|---|
| Tạo thủ công | `POST /api/preventive-care` với `{"horseId":12,"type":"VACCINATION","schedule":{"dueDate":"2030-02-11","repeatEveryDays":90,"note":"Tiêm nhắc"}}`. Chọn `VACCINATION`, `DEWORMING` hoặc `FARRIER`. Bỏ `repeatEveryDays` để tạo một lần. Lịch tự nhập giữ ngày bác sĩ chọn. |
| Sửa khi đang chờ | `PUT /api/preventive-care/{id}` với `{"dueDate":"2030-02-11","note":"..."}`. Lịch theo mẫu vẫn lùi Chủ nhật khi đổi ngày. Không gửi `repeatEveryDays` cho lịch theo mẫu hoặc móng hằng ngày. Lịch móng hằng ngày cố định ngày. |
| Hoàn tất | `POST /api/preventive-care/{id}/complete` không có body. Phản hồi có `completedAt`, `completedBy` và `nextScheduleId` nếu vừa tạo kỳ tiếp theo. Lịch móng hằng ngày chờ tác vụ lúc 00:00. |
| Hủy | `POST /api/preventive-care/{id}/cancel` không có body. Hủy lịch tiêm hoặc tẩy giun dừng chuỗi đó. Hủy kiểm tra móng hôm nay vẫn có việc ngày mai. |

Chỉ xử lý lịch `SCHEDULED`. Khi gặp `409` hãy tải lại. Backend nhắc lúc 07:00 giờ Việt Nam trước hạn 7 ngày, 1 ngày và nhắc bù một lần nếu đã đến hạn mà chưa nhắc lần cuối. Bác sĩ phụ trách nhận thông báo. Nếu không có người phù hợp, gửi cho các bác sĩ đang hoạt động. Với lịch tiêm theo mẫu, thông báo ghi tên vắc-xin và số mũi.
>>>>>>> b3a7791 (update change date)
