# Bộ dữ liệu thử nghiệm cho MySQL local

Đặt `app.seed.clean-roster=true`, `app.seed.demo-data=false` và chọn schema riêng chưa có người dùng hoặc ngựa trong `application-local.yml`. Chạy `mvn spring-boot:run` với MySQL đang hoạt động. Tài khoản MySQL cần quyền tạo schema nếu schema chưa tồn tại. Chỉ sử dụng trong môi trường thử nghiệm vì các tài khoản dùng chung mật khẩu mẫu.

Bộ mẫu có 19 tài khoản gồm manager, owner1–4, trainer1–4, vet1–4 và groom1–6. Thêm đuôi `@rtms.local` để đăng nhập. Mật khẩu lấy từ `DataInitializer.DEMO_PASSWORD`. Mỗi bác sĩ, huấn luyện viên và chủ ngựa có 3 ngựa. Mỗi Groom chăm 2 ngựa. Tám ngựa bổ sung dùng lại bốn ảnh minh họa theo nhóm.

Lần chạy đầu tạo lịch trực tuần hiện tại nếu tuần trống. Các tuần tiếp theo dùng API tạo lịch tuần. Chế độ clean-roster cũng bổ sung 8 ngựa khi nhận diện bộ mẫu cũ có đúng 17 tài khoản, 4 ngựa đang hoạt động RT-001 đến RT-004, tài khoản manager mẫu và chưa có ô A-05. Không dùng chế độ này trên cơ sở dữ liệu thật.

## Ảnh minh họa từ Wikimedia Commons

Các hồ sơ là giả lập. Ảnh gốc được liên kết trực tiếp, không chỉnh sửa. Khi hiển thị ảnh, giữ thông tin tác giả và giấy phép tương ứng.

| Ngựa | Ảnh gốc | Tác giả | Giấy phép |
|---|---|---|---|
| Mây Trắng | [ArabMare.jpg](https://commons.wikimedia.org/wiki/File:ArabMare.jpg) | Montanabw | [CC SA 1.0](https://creativecommons.org/licenses/sa/1.0/) |
| Gió Bạc | [Grey Arabian horse.jpg](https://commons.wikimedia.org/wiki/File:Grey_Arabian_horse.jpg) | Kent Pledger | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) |
| Sấm Vang | [Stallion.jpg](https://commons.wikimedia.org/wiki/File:Stallion.jpg) | Chikajay19 | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| Sao Mai | [Showhalterone.jpg](https://commons.wikimedia.org/wiki/File:Showhalterone.jpg) | Ealdgyth | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) |

### Phiếu tiêm mẫu

Trong chế độ clean-roster, khi đủ 12 ngựa mẫu đang hoạt động có bác sĩ và bảng chăm sóc dự phòng rỗng, backend tạo 12 phiếu tiêm minh họa, bắt đầu từ ngày mai, mỗi ngày hai ngựa, bỏ qua Chủ nhật và ngày nghỉ CLB. Đây là dữ liệu kiểm thử. Không tạo thêm phiếu nếu đã có dữ liệu dự phòng.
