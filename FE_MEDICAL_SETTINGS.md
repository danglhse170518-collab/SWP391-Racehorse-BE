# Frontend | Manager – Cài đặt chăm sóc y tế

**Mục tiêu** Cho phép Manager chỉnh chu kỳ chăm sóc, thời gian nghỉ tập, theo dõi sau tiêm và hai mốc nhắc lịch. Cấu hình dùng chung toàn câu lạc bộ. Kế hoạch khám định kỳ theo khu được quản lý riêng qua `/api/routine-exams/plans`.

## 1. Màn hình và quyền

Đường dẫn React đề xuất là `/manager/settings/medical-care`. Chỉ hiển thị cho `CLUB_MANAGER`. Backend kiểm tra quyền với cả hai thao tác. Dùng token đăng nhập hiện có qua `Authorization: Bearer <token>`.

| Thao tác | API | Kết quả thành công |
|---|---|---|
| Mở trang hoặc tải lại | GET `/api/settings/medical-care` | 200, trả trực tiếp đối tượng gồm 7 trường |
| Lưu toàn bộ | PUT `/api/settings/medical-care` | 200, trả trực tiếp cấu hình đã lưu |

Gửi PUT với `Content-Type: application/json`. Nếu Axios đã đặt baseURL là `/api`, chỉ gọi `/settings/medical-care`. Với Axios thông thường, đọc `response.data`. Nếu hàm dùng chung đã trả body, đọc trực tiếp từ body.

## 2. Bảy trường trên biểu mẫu

Tất cả giá trị số đều là số nguyên theo ngày. Chia giao diện thành ba nhóm như bảng dưới.

| Nhóm | Nhãn | Tên trường chính xác | Giá trị hợp lệ |
|---|---|---|---|
| Chu kỳ | Tiêm phòng | `vaccinationDays` | 1–3650 hoặc null |
| Chu kỳ | Tẩy giun | `dewormingDays` | 1–3650 hoặc null |
| Chu kỳ | Chăm sóc móng | `farrierDays` | 1–3650 hoặc null |
| Sau tiêm | Nghỉ tập | `vaccinationRestDays` | 0–3650, 0 là tắt |
| Sau tiêm | Theo dõi | `vaccinationMonitoringDays` | 0–3650, 0 là tắt |
| Nhắc lịch | Nhắc lần đầu trước | `reminderFirstDays` | 1–3650 |
| Nhắc lịch | Nhắc lần cuối trước | `reminderLastDays` | 0–3649, 0 là đúng ngày |

Mốc đầu phải lớn hơn mốc cuối. Hai mốc dùng chung cho các lịch chăm sóc dự phòng.

### Ví dụ GET khi chưa đặt chu kỳ theo ngày

```json
{
  "vaccinationDays": null,
  "dewormingDays": null,
  "farrierDays": null,
  "vaccinationRestDays": 0,
  "vaccinationMonitoringDays": 0,
  "reminderFirstDays": 7,
  "reminderLastDays": 1
}
```

**null là giá trị hợp lệ cho ba chu kỳ.** Hiện ô trống với gợi ý “Dùng chu kỳ mặc định”. Backend dùng cấu hình tháng hoặc tuần của CLB, mặc định lần lượt 6 tháng, 3 tháng và 6 tuần. API này không trả giá trị đang dùng của các khóa tháng và tuần. Không tự quy đổi 6 tháng thành 180 ngày.

### Ví dụ PUT khi Manager chỉ muốn đổi chu kỳ tiêm thành 180 ngày

Phiên bản dưới đây giữ nguyên sáu giá trị của mẫu GET phía trên. Khi triển khai, lấy sáu giá trị còn lại từ form vừa tải.

```json
{
  "vaccinationDays": 180,
  "dewormingDays": null,
  "farrierDays": null,
  "vaccinationRestDays": 0,
  "vaccinationMonitoringDays": 0,
  "reminderFirstDays": 7,
  "reminderLastDays": 1
}
```

**Luôn gửi đủ 7 trường.** Bỏ sót một chu kỳ trong PUT có thể xóa tùy chỉnh trước đó. Muốn quay lại chu kỳ theo tháng hoặc tuần, xóa nội dung ô tương ứng và gửi null.

## 3. Tích hợp React

Ví dụ dưới đây dùng Axios với baseURL đã bao gồm `/api` và interceptor gắn token. State của input dùng chuỗi để giữ được ô trống và số 0.

```js
const path = '/settings/medical-care'
const limits = {
  vaccinationDays: [1, 3650, true],
  dewormingDays: [1, 3650, true],
  farrierDays: [1, 3650, true],
  vaccinationRestDays: [0, 3650, false],
  vaccinationMonitoringDays: [0, 3650, false],
  reminderFirstDays: [1, 3650, false],
  reminderLastDays: [0, 3649, false]
}

function toForm(data) {
  const form = {}
  for (const [key, [, , optional]] of Object.entries(limits)) {
    const value = data?.[key]
    if (value === null && optional) form[key] = ''
    else if (Number.isInteger(value)) form[key] = String(value)
    else throw new Error('Kiểm tra phản hồi API, thiếu hoặc sai trường ' + key)
  }
  return form
}

function toBody(form) {
  const body = {}
  for (const [key, [min, max, optional]] of Object.entries(limits)) {
    const raw = form[key].trim()
    if (optional && raw === '') {
      body[key] = null
      continue
    }
    const n = Number(raw)
    if (!/^\d+$/.test(raw) || !Number.isInteger(n) || n < min || n > max)
      throw new Error('Giá trị không hợp lệ ở trường ' + key)
    body[key] = n
  }
  if (body.reminderFirstDays <= body.reminderLastDays)
    throw new Error('Số ngày nhắc lần đầu phải lớn hơn lần cuối.')
  return body
}

async function loadSettings(api) {
  return toForm((await api.get(path)).data)
}

async function saveSettings(api, form) {
  return toForm((await api.put(path, toBody(form))).data)
}
```

- Khi GET chưa thành công, khóa nút Lưu và cho phép Tải lại. Khi đã tải, cho sửa kể cả khi ba chu kỳ là null.
- Không dùng `if (!value)` để kết luận thiếu dữ liệu. Kiểm tra đúng tên trường, đặc biệt `reminderFirstDays` và `reminderLastDays`. Số 0 hợp lệ với ba trường.
- Khi gửi PUT, khóa nút để tránh gửi lặp. Thành công thì dùng dữ liệu trả về để cập nhật form. Nếu thất bại, giữ bản nháp và hiển thị lỗi.
- 400 thường do dữ liệu không hợp lệ. 401 cần kiểm tra phiên đăng nhập. 403 cần kiểm tra quyền Manager. Khi gặp 404, kiểm tra baseURL, tiền tố /api và phiên bản backend đang chạy.

## 4. Lịch được tính như thế nào?

**Ví dụ 180 ngày** với hai mốc nhắc 7 và 1 ngày. Giả sử bác sĩ ghi ngày tiêm gần nhất vào phiếu khám nhập chuồng và Manager đã lưu chu kỳ trước khi xác nhận nhập chuồng.

| Mốc | Ngày | Hệ thống xử lý |
|---|---|---|
| Mũi gần nhất | 01/12/2026 | Lấy từ lastVaccinationDate của phiếu khám |
| Cộng 180 ngày | 30/05/2027 | Trùng Chủ nhật, dời sang thứ Hai |
| Nhắc lần đầu | 24/05/2027 | Trước lịch đã dời 7 ngày |
| Nhắc lần cuối | 30/05/2027 | Có thể gửi thông báo vào Chủ nhật |
| Ngày hẹn | 31/05/2027 | Hiện lịch tiêm, chưa xác nhận đã tiêm |

Nếu giữ chu kỳ mặc định 6 tháng thì ngày hẹn là 01/06/2027. Nếu phiếu khám thiếu ngày tiêm gần nhất, backend bỏ qua việc tạo lịch tiêm từ lần nhập chuồng này.

- Thay đổi chu kỳ chỉ áp dụng khi sinh lịch chuẩn tiếp theo. Giữ nguyên lịch đã đặt. Với lịch riêng, bác sĩ có thể đặt repeatEveryDays. Lịch một lần không có chu kỳ riêng và không thuộc lịch chuẩn sẽ không tự lặp.
- Sau khi bác sĩ xác nhận tiêm, backend tính lần kế tiếp từ ngày thực hiện thực tế. FE tải lại lịch và dùng dueDate từ backend, tránh tự tạo phiếu trùng.
- Hai khoảng sau tiêm tính ngày tiêm là ngày 1. Phiếu hoàn thành trả restUntil và monitorUntil là ngày cuối cùng, tính cả ngày đó. Ví dụ tiêm ngày 18/12, nghỉ 3 ngày thì nghỉ hết 20/12. Việc đổi cấu hình không sửa các đợt đã bắt đầu.
- Vet xem POST_VACCINATION trong ca chăm sóc. Groom thấy lưu ý trên OBSERVATION. Trainer không thể đặt buổi tập vào ngày nghỉ, bắt đầu hay xác nhận đã tập trong thời gian nghỉ. Buổi đã đặt vẫn giữ để dời hoặc hủy.
- Dùng ngày theo múi giờ Việt Nam. Hiển thị dd/MM/yyyy, giữ giá trị ngày API theo yyyy-MM-dd.

## 5. Kiểm thử bàn giao

| Thao tác | Kết quả mong đợi |
|---|---|
| GET trả ba chu kỳ null và hai khoảng sau tiêm bằng 0 | Form dùng được, hai số 0 vẫn hiện |
| Đổi riêng tiêm phòng sang 180 rồi tải lại | Giữ 180 và sáu giá trị còn lại |
| Xóa chu kỳ tiêm rồi lưu | Gửi null, trả về chế độ tháng |
| Nhập 0 cho chu kỳ hoặc 3,5 ngày | Chặn lưu, đánh dấu ô lỗi |
| Nhập nhắc lần đầu 7, lần cuối 7 | Chặn lưu vì hai mốc bằng nhau |
| Nhập nhắc lần đầu 7, lần cuối 0 | Lưu được và nhắc lần cuối đúng ngày |
| Đổi chu kỳ khi đã có lịch | Ngày hẹn cũ giữ nguyên |
| Đăng nhập Vet hoặc Groom | Ẩn mục cài đặt, API từ chối truy cập |
