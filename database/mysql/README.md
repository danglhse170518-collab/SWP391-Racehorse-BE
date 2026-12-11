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

Sau đó chạy lần lượt các migration từ V1 đến V9 vào database `rtms` (bằng MySQL Workbench: *File → Open SQL Script* → Execute, hoặc bằng Flyway/Liquibase nếu backend dùng công cụ migration — tên file đã theo quy ước `V<số>__<mô tả>.sql` của Flyway).

Áp dụng `V5__horse_admission_compatibility.sql` sau V4 để hỗ trợ email dài, số điện thoại tùy chọn và thời điểm cập nhật của tài khoản, ngựa.

Áp dụng V7__vet_shift_assignment.sql sau V6 để thêm lịch trực, ngày lễ và bác sĩ được giao. V7 lấy bác sĩ từ phiếu khám đã ghi để giữ quyền chốt kết luận của bác sĩ đó. Với lịch hẹn cũ chưa có phiếu, quản lý dùng reschedule để bổ sung buổi hẹn và phân công từ lịch trực.

Áp dụng V8__preventive_care.sql sau V7 để lưu lịch tiêm phòng, tẩy giun và kiểm tra móng. Khóa khẩn cấp dùng các bảng medical_records và training_locks đã có.
