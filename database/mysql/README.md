# RTMS database – MySQL 8.0+

Sinh tự động từ thiết kế database trong SRS (48 bảng, 92 khóa ngoại ở V1–V2). Không sửa tay file nào đã chạy vào một database thật: muốn thay đổi thì thêm migration mới (V4, V5, …).

## Các file

| Thứ tự | File | Loại | Nội dung |
|---|---|---|---|
| 1 | `V1__create_tables.sql` | Cấu trúc | 48 bảng, khóa chính, UNIQUE, 44 ràng buộc CHECK (giá trị hợp lệ của trạng thái, giới tính, nhịp tim 20–250, số tiền > 0…) |
| 2 | `V2__add_foreign_keys.sql` | Cấu trúc | 92 khóa ngoại, `ON DELETE RESTRICT` (không xóa dây chuyền; dữ liệu có lịch sử thì khóa/ẩn chứ không xóa) |
| 3 | `V3__seed_reference_data.sql` | Dữ liệu | 5 vai trò, 26 cấu hình hệ thống (ngưỡng cảnh báo, phí cố định, hạn thanh toán…), khu "Medicine store" |
| 4 | `V4__extend_horse_registration.sql` | Cấu trúc | Bổ sung trường đăng nhập, trạng thái chuồng, đăng ký ngựa, giấy tờ, khám sức khỏe và bảng tài liệu ngựa |

Hoàn tác (chạy ngược thứ tự): `down/U4__revert_horse_registration.sql` → `down/U3__delete_reference_data.sql` → `down/U2__drop_foreign_keys.sql` → `down/U1__drop_tables.sql`.

Tài khoản Club Manager đầu tiên **không** có trong V3: ứng dụng tạo khi khởi động lần đầu để mật khẩu được băm bằng BCrypt (BR-37).

## Kiểm tra nhanh trên máy

Mở PowerShell trong thư mục này rồi chạy:

```powershell
.\test-migrations.ps1
```

Script hỏi mật khẩu MySQL (mặc định user `root`, đổi bằng `-User ten_user`), rồi:

1. tạo database tạm `rtms_migration_test`;
2. chạy V1 → V4;
3. đếm số bảng (49), khóa ngoại (94), CHECK (45), vai trò (5), cấu hình (33);
4. thử chèn dữ liệu sai (ngựa giới tính `X`, ngựa có chủ không tồn tại, thanh toán 0 đồng) — phải bị từ chối;
5. chạy U4 → U1 và kiểm tra còn 0 bảng;
6. xóa database tạm.

Kết quả cuối là `ALL CHECKS PASSED` nếu mọi thứ đúng.

## Tạo database thật cho dự án

```powershell
& "C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe" -u root -p -e "CREATE DATABASE rtms CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
```

### Luồng 1 trên dữ liệu cũ

Áp dụng [V17](V17__admission_reschedule_requests.sql) để lưu yêu cầu đổi lịch khám nhập chuồng của chủ ngựa. Migration thêm các cột tùy chọn trong `horse_admissions`, giữ các lịch hẹn và ô đã đặt của hồ sơ hiện có.

Nếu `GET /api/admissions/my` báo `No enum constant ...AdmissionStatus.EXAMINED`, kiểm tra bằng `SELECT id, status, exam_record_id FROM horse_admissions WHERE status = 'EXAMINED'`. Với schema hiện tại, [V15](V15__normalize_examined_admissions.sql) chuyển hồ sơ đã khám đang chờ quyết định sang `SCHEDULED`. Lần khám vẫn được liên kết qua `exam_record_id`. Script giữ nguyên kết luận của bác sĩ, thông tin ngựa và ô chuồng. Chạy lại truy vấn sau khi áp dụng. Nếu vẫn còn hàng `EXAMINED`, kiểm tra riêng hồ sơ và quyết định thực tế trước khi sửa. Schema mới theo V1 đã giới hạn trạng thái hợp lệ.

<a id="flow-03"></a>
### Flow 03

- Với MySQL tạo mới theo bộ SQL này, chạy V1 đến V7, sau đó V9, V10, V11, V12, V13 và V14 (V11 thêm cột `training_sessions.end_time`). **Bỏ qua V8 khi đã có bảng `preventive_care`** vì V1 hiện tại đã tạo bảng cùng tên. V10 chuyển `done_date`, `done_by` và `result_note` sang cấu trúc lịch mới, giữ các cột cũ.
- Nếu database cũ chưa có bảng `preventive_care` sau V7, chạy V8 trước V9. Nếu đã áp dụng V9, chạy [V10](V10__veterinary_care.sql) rồi tiếp tục V11, V12, V13 và V14. Không chạy lại V9 trên database đã có `follow_up_date`.
- [V12](V12__routine_exam_planning.sql) tạo ba bảng cấu hình khu, ngày khám và lượt khám. Chạy một lần sau V11 nếu Hibernate chưa tạo các bảng đó. Không cần chuyển phiếu đã lưu. Club Manager cần cấu hình lịch cho từng khu sau nâng cấp. Dữ liệu bác sĩ lấy từ `vet_shifts`.
- Chạy [V13](V13__medical_record_extra_locations.sql) sau V12 để lưu thêm vị trí chấn thương trên cùng phiếu. Vị trí đầu tiên vẫn ở `medical_records.injury_location`. Bảng `medical_record_extra_locations` lưu các vị trí còn lại theo thứ tự. Không cần chuyển đổi dữ liệu cũ.
- Chạy [V14](V14__preventive_care_templates.sql) **một lần sau V13** trên schema chưa có thay đổi V14. File này tạo `preventive_care_templates` và `preventive_vaccine_rules`, bổ sung năm cột cho `preventive_care`, khóa ngoại tới mẫu và ràng buộc duy nhất cho cặp `(horse_id, hoof_check_day)`. Các hàng cũ giữ nguyên, không tự gán mẫu hồi tố. Nếu Hibernate đã cập nhật schema, kiểm tra bảng, cột và ràng buộc trước khi bổ sung phần còn thiếu, tránh chạy lại toàn bộ V14.
- Sau nâng cấp, bác sĩ lưu mẫu qua `PUT /api/preventive-care/template` trước khi nhận ngựa mới. Không nạp sẵn chu kỳ tiêm hay tẩy giun. `system_settings` vẫn dùng cho lịch chuẩn được lập trước V14. Công việc kiểm tra móng chạy lúc 00:00 giờ Việt Nam và kiểm tra lại ngày hiện tại khi backend khởi động.
- Sao lưu trước khi nâng cấp. Dùng MySQL CLI hoặc Workbench với quyền tạo thủ tục tạm thời. Chọn đúng database và chạy cả file V10 trước khi khởi động backend. Script kiểm tra các cột đã có do Hibernate tạo. Các buổi Vừa/Nặng ở trạng thái `BLOCKED` từ hôm nay sẽ chuyển thành `CANCELED`.
- Với môi trường phát triển dùng `ddl-auto=update`, Hibernate bổ sung bảng và cột ánh xạ mới. Việc chuyển dữ liệu lịch cũ vẫn cần V10. Script `test-migrations.ps1` chỉ kiểm tra V1 đến V4.

Áp dụng `V5__horse_admission_compatibility.sql` sau V4 để hỗ trợ email dài, số điện thoại tùy chọn và thời điểm cập nhật của tài khoản, ngựa.

Áp dụng V7__vet_shift_assignment.sql sau V6 để thêm lịch trực, ngày lễ và bác sĩ được giao. V7 lấy bác sĩ từ phiếu khám đã ghi để giữ quyền chốt kết luận của bác sĩ đó. Với lịch hẹn cũ chưa có phiếu, quản lý dùng reschedule để bổ sung buổi hẹn và phân công từ lịch trực.
- [V14](V14__training_shift_booking.sql) thêm `training_sessions.shift`, `canceled_by`, `canceled_at` và bảng `training_shift_slots` (đặt buổi tập theo ca). Chạy sau V13; các cột nullable nên buổi cũ giữ nguyên, không backfill. Sức chứa mỗi ca đặt bằng `system_settings.training.max_horses_per_shift` (mặc định 3).
- [V15](V15__groom_per_horse_and_coverage.sql) thêm `horses.groom_id`, bảng `groom_leave_requests`, `groom_coverages` (Groom theo từng ngựa, báo nghỉ, trực thay) và đặt `groom.max_horses` = 2.
- [V16](V16__package_payment_after_admission.sql) thêm `horses.package_due_date` (hạn chọn gói và thanh toán tháng đầu), giá gói demo 10.000đ / 15.000đ và `package.payment_due_days` = 3.
