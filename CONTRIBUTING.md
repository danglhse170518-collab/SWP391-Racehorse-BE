# Quy ước làm việc – RTMS Backend

Nhóm: 3 backend (BE1, BE2, BE3) + 2 frontend.

## 1. Cấu trúc thư mục (theo tầng)

```
src/main/java/com/rtms
├── config/              cấu hình: AppProperties, OpenAPI, seed data (DataInitializer)
│   └── security/        SecurityConfig, JWT (JwtService, JwtAuthFilter), AuthUser
├── controller/          REST API – nhận request, @Valid, gọi service, trả DTO
├── dto/
│   ├── request/         dữ liệu client gửi lên   (LoginRequest, CreateHorseRequest…)
│   └── response/        dữ liệu trả về client    (LoginResponse, HorseResponse…)
├── entity/              @Entity – mỗi bảng một class, BaseEntity dùng chung
│   └── enums/           enum: RoleCode, HorseStatus, InvoiceStatus…
├── exception/           ApiException (lỗi nghiệp vụ)
├── handler/             GlobalExceptionHandler, ghi lỗi JSON cho security
├── repository/          JpaRepository – truy vấn database
├── response/            khung response chung: ErrorResponse, PageResponse
├── service/             nghiệp vụ, @Transactional
└── validation/          annotation kiểm tra dữ liệu tự viết (@PhoneNumber…)
```

`config/`, `exception/`, `handler/`, `response/`, `validation/`, `entity/BaseEntity` là **phần dùng chung**.
Muốn sửa phải báo cả nhóm.

## 2. Phân công theo chức năng

Mỗi chức năng là một bộ file cùng tên trong các tầng, ví dụ chức năng ngựa:
`entity/Horse` → `repository/HorseRepository` → `service/HorseService` → `controller/HorseController`
+ `dto/request/CreateHorseRequest`, `dto/response/HorseResponse`.

| Người | Chức năng (tiền tố tên file) | Bảng trong SRS |
|---|---|---|
| **BE1** | Auth, User, Role, Permission, Profile, StableArea, Stall, Horse, HorseAdmission, Notification, AuditLog, SystemSetting | roles, permissions, role_permissions, users, staff_profiles, owner_profiles, email_verifications, password_reset_codes, stable_areas, stalls, horses, horse_admissions, admission_documents, notifications, audit_logs, system_settings |
| **BE2** | TrainingPlan, TrainingSession, SessionVideo, VitalSign, ThresholdAlert, Incident, MedicalRecord, MedicalFollowup, Prescription, TrainingLock, PreventiveCare | training_plans, training_sessions, session_videos, vital_signs, threshold_alerts, incidents, incident_photos, medical_records, medical_followups, prescriptions, training_locks, preventive_care |
| **BE3** | DietPlan, CareTask, Supply, StockCount, SupplyRequest, Race, RaceEntry, CostEntry, Invoice, Payment | diet_plans, diet_items, care_tasks, care_task_items, supplies, supply_stocks, supply_transactions, stock_counts, stock_count_items, supply_requests, races, race_entries, cost_entries, invoices, invoice_lines, payments, payment_orders |

Main-flow: BE1 làm Flow 01 (đăng ký chủ ngựa, nhập chuồng); BE2 làm Flow 02, 03 (huấn luyện, y tế);
BE3 làm Flow 04, 05, 06 (chăm sóc, đua, hoá đơn).

Mỗi người chỉ sửa file có tiền tố của mình. Cần sửa file của người khác thì nhắn người đó.

## 2a. Flow 01 – chia việc cho 3 BE (nhánh `feature/flow01-skeleton`)

Khung đã có sẵn: **entity, enum, repository, DTO, controller** (đủ API trên Swagger).
Mỗi hàm trong service đang `throw ApiException.todo(...)` → gọi API sẽ nhận **501 "Chức năng chưa làm"**.
Việc của từng người là thay phần `TODO` bằng code thật theo ghi chú ngay trên hàm.

| Người | Service (code ở đây) | Controller (đã nối sẵn) | API |
|---|---|---|---|
| **BE1** | `RegistrationService`, `OwnerProfileService`, `EmailService`, `NotificationService`, `AuditLogService` | `RegistrationController`, `OwnerProfileController`, `NotificationController` | `/api/auth/register`, `/verify-email`, `/resend-code`, `/api/owner/profile`, `/api/notifications` |
| **BE2** | `HorseService`, `FileStorageService`, `AdmissionService` | `AdmissionController` | `POST /api/admissions`, `PUT /{id}`, `/{id}/documents`, `/{id}/submit`, `/my`, `GET /{id}` |
| **BE3** | `AdmissionReviewService`, `StallService` | `AdmissionReviewController`, `StallController` | `GET /api/admissions`, `/{id}/return`, `/schedule`, `/papers-check`, `/exam-queue`, `/exam`, `/admit`, `/reject`, `/api/stalls/available` |

Phụ thuộc giữa các người (gọi service của nhau, không dùng repository của nhau):
- BE2 `submit` gọi `ownerProfileService.isComplete` (BE1) và `notificationService`, `auditLogService` (BE1).
- BE3 lấy hồ sơ qua `admissionService.getEntity(id)` (BE2), chọn chuồng qua `stallService` (BE3).
- `notify`, `notifyRole`, `log` (BE1) tạm thời **không làm gì** và `EmailService` chỉ in ra log,
  nên BE2/BE3 chạy thử được trước khi BE1 làm xong.

Thứ tự gợi ý: BE1 làm `register/verify` + `OwnerProfileService.isComplete` trước; BE2 làm `getEntity`,
`createDossier`, `submit` trước để BE3 có hồ sơ mà duyệt.
Mỗi người tách nhánh từ `feature/flow01-skeleton`: `feature/flow01-be1`, `feature/flow01-be2`, `feature/flow01-be3`.

## 3. Luật giữa các tầng

- `controller` chỉ gọi `service`. **Không gọi thẳng `repository`.**
- `service` của chức năng A cần dữ liệu của chức năng B thì gọi `service` của B
  (ví dụ `TrainingPlanService` gọi `HorseService.getById`), không tự dùng `HorseRepository`.
- Controller **không trả entity**, luôn trả DTO trong `dto/response`.
- Entity được tham chiếu entity khác bằng `@ManyToOne` (ví dụ `TrainingPlan` → `Horse`).

## 4. Đặt tên

| Thành phần | Quy ước | Ví dụ |
|---|---|---|
| Bảng | snake_case, số nhiều, đúng tên trong SRS | `training_plans` |
| Cột | snake_case | `horse_id`, `created_at` |
| Entity | PascalCase, số ít | `TrainingPlan` |
| Enum | `entity/enums`, giá trị VIẾT_HOA | `AdmissionStatus.SUBMITTED` |
| Request DTO | `<Hành động><Tên>Request` | `CreateHorseRequest`, `UpdateHorseRequest` |
| Response DTO | `<Tên>Response` | `HorseResponse` |
| URL | `/api/<danh-từ-số-nhiều>`, kebab-case | `/api/horses/{id}/admissions` |

## 5. Viết code

- Entity có `id`, `created_at`, `updated_at` thì `extends BaseEntity`.
- Báo lỗi nghiệp vụ: `throw ApiException.notFound("Không tìm thấy ngựa.")`, hoặc `badRequest`, `conflict`, `forbidden`.
  Thông báo bằng **tiếng Việt, câu dễ hiểu**, không đưa mã lỗi nội bộ (SRS).
- Danh sách có phân trang trả `PageResponse.of(page, HorseResponse::from)`.
- Kiểm tra quyền: `@PreAuthorize("hasRole('CLUB_MANAGER')")` hoặc `@PreAuthorize("hasAuthority('HORSE_MANAGE')")`.
- Lấy người đang đăng nhập: tham số `@AuthenticationPrincipal AuthUser user`.
- Ngày tháng dùng `LocalDate` / `LocalDateTime`; tiền dùng `BigDecimal` (cột `DECIMAL(15,0)`).
- Số điện thoại: `@PhoneNumber` trong `validation/`.

## 6. Git

```
main  ←  dev  ←  feature/<chức-năng>
```

1. `git switch dev && git pull`
2. `git switch -c feature/horse-admission`
3. Code, chạy `mvn test`, commit.
4. `git push -u origin feature/horse-admission` rồi tạo **Pull Request vào `dev`**; ít nhất 1 bạn backend khác review.
5. Chỉ merge `dev` vào `main` khi đã chạy ổn (trước mỗi buổi demo/nộp bài).

Commit message: `<chức năng>: <việc đã làm>`, ví dụ `horse: add admission submit API`.

Không commit: `application-local.yml` (mật khẩu), `target/`, `.idea/`.

## 7. Làm việc với frontend

- API xem và thử tại `http://localhost:8080/swagger-ui.html`.
- Lỗi luôn trả về `{ "status": 400, "message": "...", "errors": { "field": "..." } }`;
  frontend hiển thị `message` (và `errors` cạnh từng ô nhập).
- Đổi tên field hoặc URL đã dùng thì báo frontend trước.
