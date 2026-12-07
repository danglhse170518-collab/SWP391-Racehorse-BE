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

## 2a. Flow 01 – khung đã có trên `main`

Entity viết **đúng theo ERD** (`database/mysql/V1__create_tables.sql`, `V2__add_foreign_keys.sql`): đúng tên bảng, tên cột, độ dài, khoá ngoại.
Mỗi entity có sẵn một repository trống (`JpaRepository`), cần truy vấn gì thì tự thêm.

| Bảng (ERD) | Entity | Enum dùng |
|---|---|---|
| users, roles, permissions, role_permissions | `User`, `Role`, `Permission` | `RoleCode` |
| owner_profiles, email_verifications | `OwnerProfile`, `EmailVerification` | |
| stable_areas, stalls, stall_assignments | `StableArea`, `Stall`, `StallAssignment` | `StallStatus` |
| horses, previous_race_records | `Horse`, `PreviousRaceRecord` | `HorseSex`, `HorseBreed`, `HealthStatus`, `LifeStatus`, `DepartureType` |
| horse_admissions, admission_documents | `HorseAdmission`, `AdmissionDocument` | `AdmissionStatus`, `QueueReason`, `DocumentType` |
| medical_records | `MedicalRecord` | `ExamType`, `Severity`, `HealthStatus` |
| notifications, audit_logs | `Notification`, `AuditLog` | |

Chưa có service, controller, DTO của Flow 01 – mỗi người tự tạo theo bảng phân công ở mục 2.
Script tạo database theo ERD: `database/mysql` (xem README). Đã kiểm tra app chạy với `ddl-auto=validate` trên database tạo từ V1–V3.
Lưu ý: `medical_records.incident_id` tạm là cột `Long`, BE2 đổi thành `@ManyToOne Incident` khi làm Flow 03.

## 2b. Flow 02 – bộ file huấn luyện (BE2)

| Lớp | File |
|---|---|
| Entity | `TrainingPlanTemplate`, `TrainingPlan`, `TrainingSession`, `SessionVideo`, `VitalSign`, `ThresholdAlert`, `TrainingLock` + enum `TrainingPhase`, `SessionIntensity`, `SessionStatus`, `PlanStatus`, `AlertMetric` |
| Service | `TrainingPlanService`, `TrainingSessionService`, `VitalSignService`, `ThresholdAlertService`, `TrainingDashboardService`, `LoadAdjustmentService`, `TrainingCoverageService`, `TrainingLockService`, `TrainingSettings`, `TrainingRules` (luật thuần), `TrainingJobs` (lịch chạy), `TrainingTemplateSeeder` |
| Controller | `TrainingTemplateController`, `TrainingPlanController`, `TrainingSessionController`, `VitalSignController`, `ThresholdAlertController`, `TrainingDashboardController` |
| Test | `Training*Test`, `LoadAdjustmentTest`, `TrainingEndToEndTest` (service, H2) và `Training*ControllerTest` (MockMvc, kiểm tra quyền) |

File dùng chung đã sửa (cộng thêm, không đổi hành vi cũ): `NotificationRepository.existsByUser_IdAndTitleAndCreatedAtAfter` (BE1),
`V1__create_tables.sql` thêm 4 cột nullable (`training_plans.closed_at`, `training_plans.created_at`, `training_sessions.completed_at`,
`training_sessions.cancel_reason`). Bản deploy cũ nhận cột mới qua `ddl-auto=update`; chạy thêm `V6__training_flow02.sql`
(chỉ thêm setting `plan.low_rating_avg`, an toàn khi chạy lại) bằng `load-tidb.ps1 -Files V6__training_flow02.sql`.
Sơ đồ ERD `.drawio` cần cập nhật 4 cột trên.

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

- Entity viết theo ERD (`database/mysql`). Bảng nào có đủ `id`, `created_at`, `updated_at` mới `extends BaseEntity`.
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

## 6a. Entity mới và database trên bản deploy

Bản deploy (Render + TiDB, xem README) chạy với `DDL_AUTO=update` (giống EXE101): mỗi lần Render build lại từ `main`,
Hibernate **tự tạo bảng / thêm cột còn thiếu** theo entity. Thêm entity rồi push là xong, không phải chạy SQL tay.

Hibernate `update` **không** làm những việc sau, nên phải tự xử lý:
- **Đổi tên cột / bảng:** Hibernate tạo cột mới bên cạnh, cột cũ (và dữ liệu) vẫn nằm đó.
- **Xoá cột, đổi kiểu, thêm NOT NULL / UNIQUE cho cột đã có dữ liệu:** không tự đổi hoặc báo lỗi khi khởi động.
  → Viết `database/mysql/V4__<mo_ta>.sql` và chạy lên TiDB (người giữ mật khẩu TiDB):
  ```powershell
  powershell -ExecutionPolicy Bypass -File databasemysqlload-tidb.ps1 -DbHost <host> -User <prefix>.root -Files V4__<mo_ta>.sql
  ```

Để ERD và script không lệch khỏi code: ai thêm bảng/cột thì **cập nhật ERD và `V1__create_tables.sql`** trong cùng commit.
Trước khi push chạy `mvn test` và chạy thử app local.
Mật khẩu TiDB và các biến bí mật trên Render không ghi vào repo, không dán vào chat nhóm công khai.

## 7. Làm việc với frontend

- API xem và thử tại `http://localhost:8080/swagger-ui.html`.
- Lỗi luôn trả về `{ "status": 400, "message": "...", "errors": { "field": "..." } }`;
  frontend hiển thị `message` (và `errors` cạnh từng ô nhập).
- Đổi tên field hoặc URL đã dùng thì báo frontend trước.
