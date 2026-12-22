# RTMS | Bàn giao FE cho lịch nhân viên và theo dõi điều trị

Phạm vi gồm Manager, Vet và Groom. Các đường dẫn màn hình dưới đây là đề xuất cho router FE. Các đường dẫn bắt đầu bằng `/api` là hợp đồng backend hiện có. Ưu tiên tái sử dụng màn hình hồ sơ, khám, kê đơn và thông báo hiện tại. Không cần tạo HTML demo.

## 1. Điều hướng và quyền

| Vai trò | Màn hình đề xuất | Thao tác chính |
|---|---|---|
| Manager | `/manager/staff-schedule` | Xem lịch theo nhân viên, tạo và sửa ca trực Vet, kiểm tra việc chưa có ca |
| Vet | `/vet/schedule` | Xem lịch cá nhân, ca trực, ngựa phụ trách, việc cần làm |
| Vet | `/vet/incidents/:id` | Tiếp nhận cảnh báo, khám, kê đơn và xem kết quả bàn giao |
| Vet | `/vet/preventive-care` | Quản lý tiêm phòng, tẩy giun, kiểm tra móng |
| Vet | `/vet/horses/:id/treatment` | Theo dõi diễn biến, đổi mẫu checklist, tái khám và mở khóa |
| Groom | `/groom/schedule` | Xem lịch cá nhân, việc đã giao, việc dự kiến, ngựa trực thay |
| Groom | `/groom/incidents/:id` | Báo bất thường, theo dõi tiếp nhận và phản hồi |

Dùng phiên đăng nhập hiện có. Lấy vai trò và ID từ tài khoản đăng nhập. Vet và Groom không có bộ chọn người khác. Không dùng thứ tự Vet 1, Groom 1 làm ID. Chỉ Manager được chỉnh lịch trực. Không cho Manager nhập kết quả khám, checklist hay xác nhận chăm sóc thay nhân viên.

## 2. Lịch tuần dùng chung

Thanh đầu trang gồm tuần trước, hôm nay, tuần sau, chọn ngày và khoảng ngày đang xem. Dùng giờ Việt Nam, ngày gửi dạng YYYY-MM-DD. Giữ tuần và bộ lọc khi quay lại từ hồ sơ. Trên desktop dùng bảy cột thứ Hai đến Chủ nhật, hàng theo ca. Trên điện thoại dùng thanh chọn ngày và danh sách việc theo giờ. Đánh dấu hôm nay bằng chữ và đường viền.

Mỗi thẻ hiển thị tên việc, tên ngựa hoặc khu, giờ nếu có, trạng thái và nút mở chi tiết phù hợp. Nhiều việc cùng giờ hiển thị thành danh sách, không đè lên nhau. Dùng màu kèm chữ hoặc biểu tượng. Xanh dương cho trực, xanh lá cho chăm sóc, vàng cho tiêm, tím cho tái khám, đỏ cho cảnh báo khẩn, xám cho nghỉ hoặc dự kiến. Không mặc định ô trống là nghỉ phép.

| Người xem | GET |
|---|---|
| Vet | `/api/vet-shifts/timetable?weekOf=2026-12-16` |
| Groom | `/api/groom-shifts/timetable?weekOf=2026-12-16` |
| Manager xem Vet | `/api/vet-shifts/timetable?weekOf=2026-12-16&vetId=42` |
| Manager xem Groom | `/api/groom-shifts/timetable?weekOf=2026-12-16&groomId=51` |

## 3. Manager quản lý lịch

Hai tab **Lịch trực thú y** và **Lịch cá nhân**. Tab cá nhân chọn vai trò rồi tìm nhân viên bằng `GET /api/staff-accounts?role=VETERINARIAN&active=true` hoặc `role=GROOM`. Hiển thị số ngựa thực tế theo người, có thể xem tải qua `GET /api/staff-accounts/workload`. Mốc 3–5 ngựa/Vet là mục tiêu phân công, không chặn cứng trên FE.

- Xem tuần bằng `GET /api/vet-shifts?weekOf=...`. Tạo lịch bằng `POST /api/vet-shifts/generate-week?weekOf=...`. Nút ghi “Bổ sung ca trống”, giữ ca đã có bác sĩ hoạt động.
- Thêm bằng `POST /api/vet-shifts`, sửa bằng `PUT /api/vet-shifts/{id}`, xóa bằng `DELETE /api/vet-shifts/{id}`. Form gồm `vetId`, `shiftDate`, `shiftType` với MORNING hoặc AFTERNOON. Dùng ID ca để sửa, không dùng ID bác sĩ.
- Ca thường tối đa 3 bác sĩ hoạt động. Chủ nhật cùng một người trực cả hai ca. Đổi người cả ngày cần xóa hai ca cũ rồi thêm hai ca mới. Cảnh báo trước khi xóa, tải lại nếu một bước lỗi. Ngày lễ lấy từ `GET /api/club-holidays`.
- Nếu hẹn nhập chuồng bị ảnh hưởng, mở hồ sơ cho Manager phân công lại qua `PUT /api/admissions/{id}/assigned-vet` với `vetId`. Không tự chuyển hồ sơ.
- Lịch Groom được tổng hợp từ việc và phân công. Dùng luồng nghỉ phép, trực thay hiện có. Chưa có API kéo thả hay tự tạo ca Groom độc lập.

## 4. Vet xem và thực hiện nhiệm vụ

Đầu trang hiển thị `vetName`, danh sách ngựa cần theo dõi `patients`, số ca trực và số việc cần xếp lại. Đọc 14 ô `slots` theo `date` và `shift`. Dùng `start`, `end`, `onDuty`, `emergencyOnly`. Ca sáng 08:00–12:00, chiều 13:00–17:00. Chủ nhật ghi “Trực cấp cứu · Nhận cảnh báo Groom”. Không đặt khám nhập chuồng, khám định kỳ hay tiêm phòng trong ca này.

| tasks[].type | Nội dung và hành động |
|---|---|
| ALERT_DUTY | Trách nhiệm trực, mở hộp thư cảnh báo. Không tính là một sự cố thực tế |
| ADMISSION_DUTY | Trực khám đầu vào, mở `GET /api/admissions/exam-queue` |
| ADMISSION | Mở hồ sơ được giao theo sourceId, dùng luồng khám và kết luận hiện có |
| INCIDENT | Mở sự cố theo sourceId và trạng thái |
| ROUND | Chỉ khám định kỳ thứ Hai hằng tuần. Mở lịch khám theo khu từ `GET /api/routine-exams/schedule` |
| PRIMARY_CARE | Chỉ hiển thị lịch chuyên môn theo chu kỳ INTERVAL. Mở hồ sơ theo horse.id |
| VACCINATION, DEWORMING, FARRIER | Mở phiếu dự phòng theo sourceId |
| FOLLOW_UP | Mở hồ sơ điều trị theo horse.id. sourceId là bệnh án tham chiếu |

Hiển thị `needsRescheduling` thành danh sách riêng có lý do cần kiểm tra ca. Không bỏ qua khi lịch trống. `dailyChecks` là khối theo dõi riêng. Không tạo thêm sự kiện trực từ checklist Chủ nhật. Không lấy giờ bắt đầu ca làm giờ hẹn chính xác.

## 5. Groom làm việc và báo sự cố

Đọc `groomName`, `days[].date`, `onLeave`, `horses` và `tasks`. Mỗi ngựa hiện tên, mã, chuồng và nhãn “Trực thay” khi covering=true. Nếu onLeave=true mà còn việc thật, giữ việc trên lịch và báo cần kiểm tra bàn giao.

- Xếp theo `time`. Với chăm sóc đây là hạn thực hiện. Với TRAINING hiển thị time–end và mở buổi tập. Giờ trống đưa vào nhóm “Chưa có giờ”. Giữ việc buổi tối, không cắt lịch ở 17:00.
- FEEDING, CLEANING, BATHING, ICE_SOAK, MEDICATION lần lượt là cho ăn, dọn chuồng, tắm, ngâm đá, cho thuốc. OBSERVATION là việc ghi sức khỏe một lần mỗi ngày, kể cả Chủ nhật. 07:00 là giờ gợi ý. Xem [phiếu sức khỏe](FE_FLOW_03.md#phiếu-sức-khỏe-hằng-ngày-và-tái-khám).
- PROJECTED hoặc thiếu sourceId chỉ cho xem. Việc tương lai phụ thuộc khẩu phần, đơn thuốc, lịch tập và phân công thay. Không gửi yêu cầu tạo việc khi mở lịch.
- Với phiếu chăm sóc PENDING được giao hôm nay, mở form xác nhận qua `POST /api/care-tasks/{id}/confirm`. Gồm items, varianceReason, note, abnormal. Nếu đánh dấu bất thường, backend đã tạo cảnh báo, tránh gửi thêm báo cáo trùng. DONE và MISSED hiển thị trạng thái tương ứng.
- Nút **Báo bất thường** độc lập luôn dễ tìm. Chọn ngựa từ `GET /api/incidents/reportable-horses`. Không có ảnh dùng `POST /api/incidents/condition-reports` với horseId, incidentType và description tối đa 1.000 ký tự. Có ảnh dùng `POST /api/incidents` dạng multipart gồm horseId, incidentType, description và photos, 1–5 ảnh JPG/PNG, tối đa 5 MB mỗi ảnh.

## 6. Cảnh báo, xử lý và bàn giao

Hiển thị ngựa, chuồng, Groom báo, thời điểm, mức khẩn, mô tả, ảnh, bác sĩ nhận cảnh báo `dutyVetName` và người thực tế xử lý `handledByName`. Hai người này có thể khác nhau. Backend ưu tiên bác sĩ phụ trách nếu đang trực, sau đó chọn bác sĩ trực khả dụng. Ngoài ca hoặc thiếu người trực, hệ thống báo Manager và các bác sĩ hoạt động. Không tự chọn người nhận trên FE.

| Trạng thái | Giao diện |
|---|---|
| OPEN | Hiển thị “Chờ tiếp nhận”. Vet gửi `POST /api/incidents/{id}/acknowledge`. BE kiểm tra lại ca hiện tại |
| IN_PROGRESS | Hiển thị người xử lý. Chỉ người đã nhận có nút khám và kê đơn |
| CLOSED | Hiển thị kết quả, thời điểm và phản hồi theo quyền. Không cho tiếp nhận lại |

Dùng `GET /api/incidents/{id}` để tải lại chi tiết. Khi khám dùng `POST /api/incidents/{id}/exam` với triệu chứng, chẩn đoán, vị trí, mức độ, kế hoạch, thuốc, ngày tái khám, lưu ý Groom và thông tin khóa tập theo form hiện tại. Khi thành công backend tự đóng sự cố. Không gọi thêm close. Nếu cấp thuốc thất bại, giữ dữ liệu form để sửa.

Khi bác sĩ khác khám thay, bác sĩ chính nhận thông báo bàn giao và tiếp tục theo dõi. Không thay người phụ trách trên hồ sơ ngựa. Groom chỉ xem phản hồi chăm sóc, không hiển thị nội dung bệnh án riêng. Dùng `GET /api/notifications` và `GET /api/incidents/notifications` để đồng bộ thông báo.

## 7. Tiêm phòng và chăm sóc dự phòng

Bộ lọc theo ngựa, loại việc và trạng thái. Đọc `GET /api/preventive-care?horseId=...&status=SCHEDULED`. Thẻ ghi tên ngựa, ngày đến hạn, ca nếu có trên lịch tuần, ghi chú và nhãn quá hạn từ overdue. Mở đúng phiếu theo id trong danh sách.

- Tạo bằng `POST /api/preventive-care`. Ví dụ cấu trúc bên dưới, thay ID và ngày bằng giá trị thực.
- Sửa bằng `PUT /api/preventive-care/{id}` chỉ gửi phần schedule bên trong. Dùng `POST /api/preventive-care/{id}/complete` hoặc `/cancel` để hoàn tất hoặc hủy.
- Chỉ Vet thao tác, Manager xem. Khóa ngày Chủ nhật cho VACCINATION, ngăn xác nhận tiêm vào Chủ nhật. Khi có nextScheduleId tải lại danh sách, không tự tạo phiếu lặp. Lịch tiêm tự sinh trùng Chủ nhật được dời sang thứ Hai.

```json
{"horseId":12,"type":"VACCINATION","schedule":{"dueDate":"2026-12-18","repeatEveryDays":null,"note":"Lịch minh họa"}}
```

## 8. Theo dõi chấn thương và checklist động

Trang hồ sơ gồm tiêu đề ngựa, bác sĩ chính, trạng thái khóa, ngày tái khám và bốn tab **Diễn biến**, **Checklist**, **Bệnh án và đơn thuốc**, **Khóa tập**. Mở từ lịch cá nhân, thông báo bàn giao hoặc `GET /api/treatment/queue`. Có thể xem bản đồ chuồng tại `GET /api/treatment/health-map`.

### 8.1. Màn hình checklist

Dùng `GET /api/horses/{id}/injury-checks?weekOf=YYYY-MM-DD`. Trên cùng là dải 7 ngày. Chọn ngày hiển thị các ca trong `days[].shifts`. Mỗi ca có giai đoạn, danh sách cần kiểm tra, trạng thái và nút “Ghi nhận” hoặc “Xem phiếu”. Nếu chưa có mẫu, cho tạo phiếu tự do trong ngày. Với ca MISSED, cho phép ghi bổ sung qua `POST /api/horses/{id}/injury-checks/supplements?checkDate=YYYY-MM-DD&shift=MORNING` và kèm planId khi có mẫu. Nhóm lịch sử theo checkDate, hiển thị checkedAt là thời điểm bác sĩ nhập phiếu. Không hoàn thành ngày hoặc ca tương lai.

| Giá trị | Nhãn | Hành động |
|---|---|---|
| DUE | Cần kiểm tra | Mở phiếu hiện tại |
| DONE | Đã ghi nhận | Xem phiếu, cho đánh giá lại trong ca hiện tại |
| MISSED | Bỏ sót | Xem lại, không tự điền |
| UPCOMING | Sắp tới | Xem mẫu, chưa nhập kết quả |

Phân nhóm phiếu trước 13:00 là sáng, từ 13:00 là chiều theo giờ Việt Nam. Quyền bác sĩ trực thay vẫn theo khung giờ trực. Ưu tiên trạng thái từng ca vì buổi sáng có thể hoàn thành trong khi chiều chưa đến. `history` lưu các lần kiểm tra kể cả sau khi mở khóa. Dùng đúng template trên từng phiếu lịch sử.

### 8.2. Đổi mẫu theo bệnh án và giai đoạn

Nút **Thay đổi checklist** mở bảng bên phải. Hiện ngựa và bệnh án liên quan, nhập tên giai đoạn tối đa 100 ký tự, chọn ca và ngày hiệu lực. Danh sách mục cho thêm, xóa, sắp xếp, đổi tên, sao chép nhãn từ ca trước. Không sao chép kết quả và ghi chú cũ. Mỗi nhãn tối đa 120 ký tự, tối đa 30 mục, không trùng sau chuẩn hóa.

Nút **Lưu phiên bản mới** gọi `POST /api/horses/{id}/injury-checks/plans`.

```json
{"stage":"Theo dõi ban đầu","shift":"MORNING","effectiveFrom":"2026-12-18","labels":["Tình trạng băng chân trái","Thay đổi so với lần trước"]}
```

Mẫu gắn với bệnh án do backend xác định. Không cho sửa ca đã qua. Hai ca có mẫu độc lập. Đổi cả hai cần hai lần lưu và báo rõ kết quả từng lần. Mẫu có hiệu lực đến khi có phiên bản mới cùng ca. Danh sách rỗng dừng mẫu riêng của ca từ ngày chọn, cần xác nhận. Tải lại tuần khi lưu xong.

### 8.3. Phiếu kiểm tra

Mỗi mục dùng một nhóm lựa chọn NORMAL, ABNORMAL, NOT_ASSESSED tương ứng Bình thường, Bất thường, Chưa đánh giá. Không tự chọn Bình thường. Năm mục gốc là ăn uống, hành vi, vùng chấn thương, biểu hiện khó chịu và vận động. Theo dõi thông thường có thể bỏ mục gốc không phù hợp. Mỗi nhãn trong mẫu ca phải có một dòng trả lời. Cho thêm mục phát sinh, ghi chú riêng tối đa 500 ký tự. Ghi chú chung bắt buộc, tối đa 1.000 ký tự.

`POST /api/horses/{id}/injury-checks?planId={template.id}`. Khi chưa có mẫu thì bỏ planId. Ví dụ phiếu cho mẫu trên.

```json
{
  "appetite": "NORMAL",
  "items": [
    {"label":"Tình trạng băng chân trái","finding":"NORMAL","note":"Băng khô"},
    {"label":"Thay đổi so với lần trước","finding":"NOT_ASSESSED"}
  ],
  "decision":"CONTINUE_MONITORING",
  "note":"Ghi nhận trong ca sáng"
}
```

Ba kết luận gồm CONTINUE_MONITORING (Tiếp tục theo dõi), REQUEST_REVIEW (Đề nghị đánh giá lại) và READY_FOR_CLEARANCE (Đề nghị mở khóa). Đề nghị đánh giá lại chưa tự tạo lịch hẹn. Chỉ bật lựa chọn đề nghị mở khóa khi đủ năm mục gốc và toàn bộ mục bổ sung đều NORMAL. Lưu lại tạo bản ghi mới. Với lỗi 409 do đổi mẫu, giữ bản nháp, tải mẫu mới, đánh dấu mục thay đổi và yêu cầu bác sĩ xác nhận lại.

### 8.4. Tái khám và mở khóa

- Bệnh sử dùng `GET /api/horses/{id}/medical-history`. Lịch sử tái khám dùng `GET /api/horses/{id}/treatment-exams`. Gửi lần tái khám mới bằng POST cùng đường dẫn, gồm chẩn đoán, recovered, kế hoạch và ngày hẹn khi cần.
- Xem khóa bằng `GET /api/horses/{horseId}/training-lock`. Đặt khóa bằng POST cùng đường dẫn với reason. Khi khóa, hiển thị cảnh báo và các buổi tập bị ảnh hưởng theo phản hồi.
- Hiện riêng **Đã ghi checklist**, **Đã xác nhận hồi phục**, **Đã mở khóa**. Không suy ra trạng thái này từ trạng thái khác.
- Mở khóa là thao tác thủ công. Kiểm tra phiếu mới nhất hôm nay thuộc đúng đợt khóa và mẫu hiện hành, có READY_FOR_CLEARANCE. Bệnh án mới nhất phải là FOLLOW_UP sau lần khóa, recovered=true, ngựa ELIGIBLE và không còn yêu cầu theo dõi. Backend quyết định cuối cùng.
- Hộp thoại xác nhận yêu cầu lý do 1–500 ký tự. Gửi `POST /api/horses/{horseId}/training-lock/lift` với reason. Thành công thì tải lại khóa, hồ sơ, lịch và hàng đợi. Giữ lịch sử phiếu cũ. Không tự khôi phục các buổi tập đã hủy.

## 9. Trạng thái và nghiệm thu

Khi đổi tuần hoặc nhân viên, bỏ kết quả truy vấn cũ. Phân biệt đang tải, không có lịch và lỗi tải. Chặn gửi lặp trong lúc lưu. Lỗi 400 hiển thị cạnh trường, 401 yêu cầu đăng nhập, 403 báo thiếu quyền, 404 tải lại danh sách, 409 hiển thị lý do từ BE và làm mới dữ liệu liên quan. Không ghi dữ liệu y tế nhạy cảm vào URL hoặc log trình duyệt.

| Tình huống kiểm thử | Kết quả cần thấy |
|---|---|
| Manager đổi từ Vet sang Groom | Đúng tên, ngựa, lịch và quyền của nhân viên mới |
| Groom nghỉ có người thay | Nhân viên thay thấy ngựa trực thay. Việc dự kiến không có nút xác nhận |
| Vet chính và Vet khác cùng trực | Vet chính được ưu tiên nhận cảnh báo của ngựa mình |
| Vet khác khám thay | Lưu đúng người khám, Groom nhận phản hồi, Vet chính nhận bàn giao |
| Chủ nhật | Chỉ ca trực cảnh báo Groom, không xếp tiêm hay khám định kỳ. Checklist điều trị hiện riêng |
| Phiếu tiêm không có ca | Hiện ở danh sách cần xếp lại, không mất phiếu |
| Mẫu sáng và chiều khác nhau | Hoàn thành sáng không đánh dấu xong chiều |
| Chuyển giai đoạn hoặc đổi mẫu trên máy khác | Mẫu mới áp dụng đúng ca, phiếu cũ giữ nguyên, mẫu lỗi thời được cảnh báo |
| Đủ checklist nhưng thiếu tái khám | Trạng thái khóa không đổi |
| Mở khóa thành công | Ngừng hiển thị việc theo dõi của đợt đã kết thúc, vẫn tra được lịch sử |

Đối chiếu chi tiết request và response tại [API_FRONTEND.md](API_FRONTEND.md) và [FE_FLOW_03.md](FE_FLOW_03.md).

### Ưu tiên lịch tái khám trên thời khóa biểu bác sĩ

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

## Cài đặt sau tiêm

Manager xem và lưu 7 giá trị qua GET và PUT `/api/settings/medical-care` theo API_FRONTEND.md. Trong lịch bác sĩ, POST_VACCINATION là nhắc theo dõi dự kiến trong ca chăm sóc, sourceId trỏ đến phiếu tiêm. Không hiện nút xác nhận tiêm lần nữa. Lịch Groom dùng nhãn theo dõi sau tiêm trên OBSERVATION lúc 07:00 và 16:00. Khoảng này độc lập với checklist bệnh án và không biến Chủ nhật thành ca khám thường.

## Manager · Kế hoạch khám định kỳ từng khu

Dùng GET `/api/routine-exams/plans`. Duyệt areas theo tên và nối plans, rounds theo areaId. Khu thiếu plan vẫn có thể thiết lập. Mỗi khu chọn ngày áp dụng và ca MORNING hoặc AFTERNOON vào thứ Hai hằng tuần. Hiện bác sĩ theo onDuty của lượt thực tế, kể cả khi chưa có người trực. Thêm ca trực sẽ ảnh hưởng các khu cùng ngày và ca.

Lưu riêng bằng PUT `/api/routine-exams/plans/{areaId}` với `{"startDate":"2030-02-11","intervalWeeks":1,"shifts":{"MONDAY":"MORNING"}}`. Dừng bằng DELETE cùng đường dẫn. Giữ nguyên lượt đã có phiếu và các khu còn lại.
