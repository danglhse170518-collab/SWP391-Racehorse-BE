# Luồng 3 · Những phần frontend cần bổ sung

Mục tiêu demo là đi từ **Groom báo tình trạng → bác sĩ nhận thông báo và khám → kê thuốc, dặn dò → khóa tập nếu cần → tái khám → gỡ khóa → HLV xếp lịch mới**. Đối chiếu các màn hình hiện có với danh sách dưới đây. Có thể dùng lại màn hình và biểu mẫu đã có trong ứng dụng FE.

- [API Luồng 3 và mẫu JSON có đơn thuốc](API_FRONTEND.md#flow-03)
- [Trang demo của backend](src/main/resources/static/horse-workflow.html) và [mã xử lý giao diện thú y](src/main/resources/static/veterinary-care.js). Khi backend chạy ở cổng mặc định, mở [trang demo](http://localhost:8080/horse-workflow.html).

## 1. Phân việc theo vai trò

| Vai trò | Màn hình cần bổ sung hoặc cập nhật | Người dùng cần làm được gì? |
|---|---|---|
| Người chăm ngựa · `GROOM` | Sự cố chuồng trại | Chọn ngựa mình chăm, mô tả tình trạng, thêm ảnh nếu có và xem phản hồi của bác sĩ. |
| Bác sĩ · `VETERINARIAN` | Hộp thư sự cố, bệnh án, đơn thuốc, hàng chờ điều trị | Nhận ca, khám, kê thuốc, khóa tập, tái khám và gỡ khóa. |
| Bác sĩ · `VETERINARIAN` | Khám nhập chuồng, khám định kỳ, chỉ số sau tập, lịch dự phòng, bản đồ sức khỏe | Ghi chỉ số, xem cảnh báo, xử lý lịch đến hạn và truy cập hồ sơ từ ô chuồng. |
| HLV trưởng · `HEAD_TRAINER` | Lịch tập, giáo án, đăng ký đua, hồ sơ ngựa | Xem sự cố, bản đồ, bệnh án và lịch sử khóa theo quyền. Dừng buổi đang tập khi cần và xếp lại lịch sau khi gỡ khóa. |
| Quản lý · `CLUB_MANAGER` | Giám sát sức khỏe, kho, chi phí | Xem sự cố, bản đồ, lịch dự phòng, bệnh án, lịch sử khóa và chi phí. Kiểm tra tồn kho thuốc. |
| Chủ ngựa · `HORSE_OWNER` | Ngựa của tôi, lịch sử y tế, chi phí và thông báo | Xem bệnh án, thuốc, lịch sử khóa, chi phí và thay đổi đăng ký đua của ngựa mình. |

Chỉ bác sĩ có nút ghi bệnh án, kê đơn, sửa phiếu, thêm ghi chú, đặt hoặc gỡ khóa và cập nhật lịch dự phòng. Tách quyền xem **Bệnh án** khỏi **Giấy tờ**. Nếu một tab trả `403`, các tab được phép xem vẫn phải hoạt động.

## 2. Các màn hình cần cho demo chính

### 2.1. Báo sự cố và tiếp nhận

- [ ] Groom chọn ngựa từ `GET /api/incidents/reportable-horses`. Hiện ô chuồng, mã và tên. Nếu danh sách rỗng, báo chưa có ngựa được giao.
- [ ] Khi không có ảnh, gọi `POST /api/incidents/condition-reports` với JSON `{"horseId":12,"description":"Đi không đều từ sáng nay","incidentType":"LAMENESS"}`. Cần mô tả từ 1 đến 1.000 ký tự. Bỏ `incidentType` nếu chưa xác định, máy chủ dùng `OTHER`.
- [ ] Khi có ảnh, chỉ gửi `POST /api/incidents` bằng `FormData` với `horseId`, `incidentType`, `description` và 1–5 ảnh JPG/PNG, tối đa 5 MB mỗi ảnh. Dùng `formData.append('photos', file)` cho từng ảnh. Để trình duyệt tự đặt `Content-Type`.
- [ ] Các loại gồm bỏ ăn `OFF_FEED`, dấu hiệu đau bụng `COLIC_SIGNS`, sốt `FEVER`, trầy móng `HOOF_SCRATCH`, què chân `LAMENESS` và khác `OTHER`. Với báo cáo kèm ảnh, mô tả tối đa 1.000 ký tự và bắt buộc với `OTHER`. Hiện nhãn **Khẩn** theo `urgent` do backend trả về.
- [ ] Khi Groom xác nhận việc chăm sóc qua `POST /api/care-tasks/{id}/confirm` với `abnormal: true`, hệ thống tạo báo cáo từ loại việc và `note`. Không gửi thêm báo cáo cho cùng lần xác nhận.
- [ ] Hiện thông báo trong ứng dụng cho bác sĩ phụ trách. Nếu ngựa chưa có bác sĩ phụ trách đang hoạt động, hệ thống báo cho tất cả bác sĩ đang hoạt động. Nếu không có người nhận, hiện lỗi `409` và giữ nội dung để gửi lại.
- [ ] Groom và bác sĩ tải `GET /api/incidents/notifications?page=0&size=5`. Hiện số chưa đọc từ `totalItems`. Khi bấm **Mở báo cáo**, lấy mã ở cuối `link` để gọi `GET /api/incidents/{incidentId}`. Khi mở thành công, gọi `POST /api/notifications/{notificationId}/read`. Trang demo làm mới thông báo mỗi 30 giây.
- [ ] Dùng `GET /api/incidents` và `GET /api/incidents/{incidentId}`. Giữ thứ tự ưu tiên của API. Hiện `typeLabel`, `statusLabel`, ảnh, người báo, thời điểm báo, `handledByName` và `handlingNote`. Groom chỉ xem sự cố mình báo hoặc thuộc ngựa mình chăm.

| Trạng thái | Thao tác dành cho bác sĩ |
|---|---|
| `OPEN` | **Tiếp nhận** gọi `POST /api/incidents/{incidentId}/acknowledge`. Chờ thành công rồi mở phiếu khám. |
| `IN_PROGRESS` và `handledById === user.id` | **Lập bệnh án** gọi `POST /api/incidents/{incidentId}/exam`. Nếu chỉ cần ghi nhận xử lý, dùng **Đóng kèm ghi chú** qua `POST /api/incidents/{incidentId}/close` với `{"note":"…"}`. |
| `IN_PROGRESS` do bác sĩ khác nhận | Hiện tên bác sĩ nhận ca và chế độ chỉ xem. |
| `CLOSED` | Ẩn nút tiếp nhận và lập phiếu. Nếu có quyền xem, tìm bệnh án qua `incidentId` trong lịch sử y tế của ngựa. Sự cố đóng bằng ghi chú có thể không có bệnh án. |

Groom nhận thông báo khi bác sĩ tiếp nhận. Lưu phiếu khám thành công sẽ tự đóng sự cố và báo cho Groom về tình trạng, lưu ý chăm sóc, khóa tập và lịch tái khám nếu có. FE chỉ gửi **một** yêu cầu lưu phiếu, không gọi thêm `/close`.

### 2.2. Dùng chung biểu mẫu khám sự cố và tái khám

| Nhóm trường | Cách hiển thị và kiểm tra |
|---|---|
| `symptoms`, `diagnosis`, `treatmentPlan` | Mỗi trường tối đa 1.000 ký tự. Luôn cần chẩn đoán. Khám sự cố cần thêm triệu chứng. |
| `severity`, `injuryLocations` | Cho chọn nhiều vị trí từ `GET /api/treatment/injury-locations` và một mức độ chung cho phiếu. Gửi mảng tên, ví dụ `["Chân trước bên trái","Vai"]`. Bỏ chọn chấn thương thì bỏ mức độ và gửi `[]`. |
| `healthStatus` | Khám sự cố không có chấn thương mới cho chọn `ELIGIBLE` hoặc `MONITORING`. Nếu có mức độ, hiển thị kết quả do máy chủ tính. |
| `weightKg`, `examFee`, `followUpDate` | Tùy chọn. Cân nặng 50–1.500 kg, tối đa một chữ số thập phân. Phí khám là số nguyên không âm theo VND. Ngày hẹn từ hôm nay, gửi dạng `YYYY-MM-DD`. |
| `placeLock`, `lockReason` | Khi chủ động chọn khóa tập, bắt buộc nhập lý do từ 1 đến 500 ký tự. Mức `SEVERE` tự bật khóa, mặc định lý do là “Chấn thương nặng”. |
| `careWarning` | Chỉ hiện khi khám báo cáo. Tối đa 250 ký tự. Gửi lưu ý cho Groom độc lập với lựa chọn khóa tập. Không đưa chẩn đoán và đơn thuốc vào thông báo. |
| `recovered` | Chỉ hiện khi tái khám. Bắt buộc chọn đã hồi phục hoặc cần tiếp tục theo dõi. Khi chọn đã hồi phục, bỏ mức độ, vị trí, ngày hẹn và đặt `placeLock=false`. |

Trước khi lưu, hiển thị tác động để bác sĩ kiểm tra. Mức nhẹ `MILD` chuyển sang theo dõi. Mức vừa `MODERATE` và nặng `SEVERE` chuyển sang chấn thương. Ngựa đang cách ly vẫn giữ trạng thái cách ly khi chưa xác nhận hồi phục. **Chấn thương, cách ly hoặc khóa tập sẽ hủy lượt đăng ký đua còn hiệu lực của giải chưa diễn ra.** Khóa tập còn hủy các buổi Vừa/Nặng đã lên lịch từ hôm nay.

### 2.3. Đơn thuốc và tồn kho

- [ ] Nạp danh mục đang hoạt động từ `GET /api/supplies?category=MEDICINE` và tồn từ `GET /api/supplies/stocks`. Ghép `id` của thuốc với `supplyId` của dòng tồn. Hiện tên, đơn vị, đơn giá và số lượng còn. Vô hiệu hóa thuốc hết tồn.
- [ ] Cho thêm, xóa tối đa 50 dòng `medicines[]`. Mỗi thuốc chỉ được chọn một lần. Gửi `supplyId`, `quantity` lớn hơn 0 với tối đa hai chữ số thập phân, `dosage` bắt buộc tối đa 100 ký tự, `durationDays` nguyên dương và `instructions` tùy chọn tối đa 500 ký tự.
- [ ] Hiện tiền thuốc tạm tính theo từng dòng và phí khám. Trường `prescription` cũ chỉ là văn bản. Muốn trừ kho và ghi phí phải gửi `medicines` trong chính phiếu khám.
- [ ] Nếu bất kỳ thuốc nào thiếu tồn, giữ dữ liệu đã nhập, tải lại tồn và hiển thị lỗi `409` để bác sĩ sửa. Toàn bộ lần lưu đã được hoàn tác. Không gửi riêng yêu cầu trừ kho, ghi phí hoặc đóng sự cố.

### 2.4. Tái khám, khóa và gỡ khóa

1. Mở `GET /api/treatment/queue` và hiển thị `code`, `name`, `healthStatus`, `trainingLocked`. Ngựa có thể đã `ELIGIBLE` nhưng còn khóa. Giữ ngựa đó trong danh sách cho đến khi tải lại hàng chờ từ API.
2. Tải `GET /api/horses/{horseId}/medical-history` và `GET /api/horses/{horseId}/training-lock`. Lịch sử khóa trả mảng. Khóa có `liftedAt` rỗng vẫn đang mở. Hiện người đặt, lý do, thời điểm, người gỡ, `liftReason` và `recoveryRecordId`.
3. **Khóa khẩn cấp** chỉ hiện khi chưa khóa. Gửi `POST /api/horses/{horseId}/training-lock` kèm `{"reason":"…"}`. Nếu bác sĩ đã chọn đặt khóa trong phiếu khám thì không gọi lại API này.
4. **Lưu tái khám** gọi `POST /api/horses/{horseId}/treatment-exams`. Trường hợp hồi phục có thể gửi `{"diagnosis":"Đã hồi phục","recovered":true}`. Tải lại bệnh án mới nhất và trạng thái khóa.
5. **Gỡ khóa** là thao tác riêng. Chỉ cho phép khi ngựa đang khóa, đã đủ điều kiện, phiếu mới nhất là `FOLLOW_UP` có `recovered=true` và được lập sau lần đặt khóa hiện tại. Gửi `POST /api/horses/{horseId}/training-lock/lift` với lý do bắt buộc từ 1–500 ký tự. Nếu bị từ chối, hiển thị lý do và tải lại dữ liệu. Không dùng kết quả hồi phục của đợt trước.

| Lệnh lưu | Đọc phản hồi ở đâu? |
|---|---|
| Khám sự cố | Bệnh án ở `result.exam`. Nếu vừa tạo khóa, thông tin khóa ở `result.lock`. |
| Tái khám, sửa phiếu, thêm ghi chú | Kết quả là chính bệnh án. Tải lại lịch sử khóa nếu thao tác có thể thay đổi trạng thái. |
| Đặt hoặc gỡ khóa trực tiếp | Đọc `trainingLocked`, `canceledSessions`, `warnings` và `inProgressSessionIds` ở cấp ngoài cùng. Trường cũ `blockedSessions` luôn bằng 0. |

### 2.5. Bệnh án và ghi chú

- [ ] Dùng `GET /api/horses/{horseId}/medical-history` cho toàn bộ lịch sử. Phân biệt `ADMISSION`, `ROUTINE`, `INCIDENT` và `FOLLOW_UP`. API `GET /api/horses/{horseId}/treatment-exams` chỉ có các lần tái khám. Hiển thị đơn cũ, `medicines[]`, `notes[]`, phí khám và ngày hẹn nếu có.
- [ ] Nút **Sửa** chỉ hiện cho bác sĩ lập phiếu khi `vetId === user.id` và chưa đủ 24 giờ từ `examDate`. Gửi các trường thay đổi qua `PATCH /api/medical-records/{recordId}`. Chỉ gửi triệu chứng, chẩn đoán, phác đồ, vị trí, mức độ hoặc ngày hẹn. Không sửa đơn đã xuất hoặc phí. Chỉ đổi mức độ trên phiếu mới nhất, có vị trí chấn thương, chưa hồi phục và không phải phiếu nhập chuồng.
- [ ] **Thêm ghi chú** dùng `POST /api/medical-records/{recordId}/notes` với `{"note":"…"}`, tối đa 1.000 ký tự. Sau 24 giờ, giữ nguyên nội dung phiếu gốc và cho phép bác sĩ thêm ghi chú.

- [ ] Khi xem lịch sử, hiển thị tất cả phần tử của `injuryLocations`. Nếu BE cũ chỉ có `injuryLocation`, hiển thị vị trí đơn đó. Khi sửa, chọn sẵn toàn bộ vị trí và chỉ gửi `injuryLocations` khi danh sách thay đổi. Xem [quy tắc API](API_FRONTEND.md#vị-trí-chấn-thương-trên-phiếu-khám).

## 3. Các màn hình liên quan

| Màn hình | Nội dung cần làm |
|---|---|
| Khám nhập chuồng | Trong hàng chờ `GET /api/admissions/exam-queue`, phân biệt `WAITING_EXAM` với `WAITING_CONCLUSION`. Khi lập phiếu, gửi `POST /api/admissions/{admissionId}/exam` với cân nặng và bộ ba `heartRateBpm` (20–250), `respiratoryRate` (4–150), `temperatureC` (35–42, tối đa một chữ số thập phân). Thêm ba ngày gần nhất `lastVaccinationDate`, `lastDewormingDate`, `lastFarrierDate`, không chọn ngày tương lai. Ngày chưa biết để trống. Nếu đã có phiếu, chỉ gửi kết luận qua `/exam-decision`. |
| Club Manager cấu hình lịch | Tải `GET /api/routine-exams/plans` và `GET /api/stable-areas`. Chọn khu nuôi ngựa, ngày áp dụng, chu kỳ tuần và ca theo từng ngày thứ Hai đến thứ Bảy. Lưu bằng `PUT /api/routine-exams/plans/{areaId}`. Cho phép dừng lặp bằng `DELETE` cùng đường dẫn. Hiện tất cả bác sĩ `onDuty` của mỗi lượt và cho bổ sung ca trực còn trống. |
| Nhắc lịch định kỳ | Mở `GET /api/routine-exams/reminders` và lọc lịch theo cả khu lẫn ngày khi bấm thông báo. Tất cả bác sĩ trực ca đó nhận lịch trước một ngày. Khi nhận `409` do đồng nghiệp đã lưu phiếu, tải lại danh sách và hiển thị **Đã khám**. |
| Khám định kỳ | Tải `GET /api/routine-exams/schedule`. Gửi `POST /api/horses/{horseId}/routine-exams` với `healthStatus`, `weightKg` và các trường tùy chọn `note`, `examFee`, `injuryLocations`. Cho chọn nhiều vị trí như phiếu sự cố, không bắt buộc mức độ. Khi khám theo lịch, giữ đúng `scheduledFor` và `stallId`. Nếu đang điều trị, hướng bác sĩ sang tái khám để xác nhận hồi phục. |
| Chỉ số sau tập | `GET /api/training-sessions/pending-vitals` trả các buổi Vừa/Nặng còn hạn. Hiển thị hạn `deadline` do API trả. Gửi `POST /api/training-sessions/{sessionId}/vital-signs` với nhịp tim và thân nhiệt bắt buộc, nhịp thở, tốc độ và cân nặng tùy chọn. Hiện `alerts[]` sau khi lưu. |
| Bản đồ sức khỏe | `GET /api/treatment/health-map` trả mảng. Nhóm theo `area`, hiển thị `stall`, `name`, `code`, nhãn sức khỏe và trạng thái khóa. Dùng `horseId` để mở hồ sơ. Dùng chữ kèm màu để phân biệt tình trạng. |
| Chăm sóc dự phòng | `GET /api/preventive-care` trả mảng, lọc theo `horseId` và `status`. Tạo ba nhóm `SCHEDULED`, `COMPLETED`, `CANCELED`. Đánh dấu đỏ kèm nhãn **Quá hạn** nếu `overdue=true`. Chỉ bác sĩ được tạo, sửa, hoàn tất và hủy. Chỉ hiện thao tác cập nhật với lịch `SCHEDULED`. Xem cách gửi dữ liệu trong [API Luồng 3](API_FRONTEND.md#flow-03). |
| Lịch tập và thi đấu | Hiển thị `CANCELED` là **Đã hủy**. Giữ buổi Nhẹ trên lịch và vẫn kiểm tra điều kiện tập. Với buổi `IN_PROGRESS` được cảnh báo, HLV phụ trách có thể dừng qua `POST /api/training-sessions/{sessionId}/cancel` kèm `reason`. Sau gỡ khóa, HLV xếp lại lịch và chọn `RECOVERY` cho giáo án mới đầu tiên. Không tự khôi phục buổi tập hoặc lượt đua. |
| Chi phí và thông báo | Chủ ngựa và quản lý xem `GET /api/horses/{horseId}/costs?month=YYYY-MM` với nhóm `MEDICAL`. Khi hủy lượt đua, phí đã lập hóa đơn vẫn được giữ. Dùng `GET /api/notifications` và `POST /api/notifications/{id}/read` để mở đúng màn hình theo quyền và đánh dấu đã đọc. |

### Bộ đếm chăm sóc dự phòng của bác sĩ

**Luồng thao tác** — Mở *Chăm sóc dự phòng* → chọn khu chuồng → chọn ngựa → xem lịch và ghi nhận thực hiện. Bác sĩ có thêm nút *Cấu hình mẫu chung*. Xem [hợp đồng API và JSON mẫu](API_FRONTEND.md#preventive-care). Lịch khám định kỳ theo ca của Club Manager tiếp tục ở màn hình riêng.

1. **Cấu hình mẫu chung.** Đọc `GET /api/preventive-care/template`. Dùng `availableVaccines` để vẽ các ô chọn và `vaccines` để đánh dấu loại đã bật. Với mỗi loại được chọn, nhập số ngày tới mũi đầu, số mũi cơ bản, khoảng cách giữa các mũi nếu có nhiều mũi và chu kỳ nhắc. Cho nhập chu kỳ tẩy giun riêng. Hiển thị kiểm tra móng mỗi ngày, kể cả Chủ nhật, dưới dạng chỉ đọc.
2. **Lưu mẫu.** Gửi `PUT /api/preventive-care/template` một lần với tất cả loại đang bật. Hiển thị rõ *Mẫu mới chỉ áp dụng cho ngựa nhập chuồng sau khi lưu*. Nếu `configured=false`, nhắc bác sĩ cấu hình để có lịch tiêm và tẩy giun tự động. Trên màn hình xác nhận nhập chuồng, hiển thị `warnings[]` do API trả về.
3. **Danh sách theo khu.** Tải `GET /api/preventive-care/monitoring`. Mỗi `areaId` là một nhóm có tên khu và số ngựa. Mỗi `horseId` là một dòng với mã ô, mã và tên ngựa, sức khỏe, ngày nhập, số ngày đã ở chuồng, số lịch chờ, số lịch trễ và hạn gần nhất. Giữ cả ngựa chưa có lịch. Nếu `daysRemaining` là `null`, hiện *Chưa có lịch chờ*. Nếu bằng 0, hiện *Hôm nay*. Nếu âm, hiện *Quá hạn N ngày* theo trị tuyệt đối.
4. **Chi tiết từng ngựa.** Dùng `GET /api/preventive-care?horseId={horseId}&status=SCHEDULED`. Hiển thị theo `dueDate`. Nếu khác `nominalDueDate` và cả hai có giá trị, thêm chú thích *Đã lùi từ Chủ nhật về thứ Bảy*. Với `vaccineName` hiển thị *Mũi X/Y* hoặc *Nhắc lần N*. Dùng `dailyHoof` để nhận biết kiểm tra móng hằng ngày. Lịch cũ không có tên vắc-xin vẫn hiển thị theo `type`.
5. **Ghi nhận.** Cho sửa ngày tiêm và tẩy giun theo mẫu nhưng ẩn ô chu kỳ. Khóa ngày và chu kỳ của việc kiểm tra móng hằng ngày. Cảnh báo trước khi hủy vì hủy tiêm hoặc tẩy giun sẽ dừng chuỗi đó. Sau thao tác, tải lại chi tiết và bảng theo khu. Nếu có `nextScheduleId`, đánh dấu kỳ mới. Backend tính ngày và gửi thông báo. FE chỉ cần làm mới dữ liệu khi sang ngày theo giờ Việt Nam.

## 4. Kiểm tra trước khi bàn giao

- [ ] Dùng đúng ID của từng tài nguyên. `incidentId` để khám sự cố, `horseId` để tái khám hoặc khóa tập, `recordId` để sửa bệnh án, `admissionId` để khám nhập chuồng. Danh sách phân trang đọc `items`, bắt đầu từ `page=0`.
- [ ] Khóa nút gửi trong lúc chờ. Nếu mất kết nối sau khi gửi, tải lại trạng thái trước khi thử lại để tránh tạo thêm phiếu hoặc trừ thuốc hai lần. Hiển thị `errors` theo trường khi gặp `400`, xử lý phiên đăng nhập với `401`, giới hạn quyền với `403`, báo dữ liệu không còn với `404` và hiển thị `message` khi có xung đột `409`.
- [ ] Thử báo nhanh không có ảnh. Bác sĩ mở thông báo, tiếp nhận và chỉ gửi lưu ý. Groom xem được phản hồi và buổi tập Vừa vẫn còn trên lịch. Thử lại khi chọn khóa tập, kiểm tra ô lý do bắt buộc và thông báo cho HLV.
- [ ] Hai bác sĩ mở cùng sự cố. Sau khi một người tiếp nhận, người còn lại không thể lập phiếu. Khi lưu thành công, chỉ có một bệnh án gắn với sự cố.
- [ ] Kê hai thuốc, trong đó thuốc thứ hai vượt tồn. Kiểm tra sự cố vẫn đang xử lý, không có phiếu mới, thuốc thứ nhất không bị trừ và không phát sinh phí.
- [ ] Thử chấn thương nặng với một buổi Nhẹ, một buổi Vừa/Nặng, một buổi đang diễn ra và một lượt đua sắp tới. Kiểm tra cảnh báo, lịch bị hủy, tồn kho, chi phí và thông báo sau khi tải lại.
- [ ] Thử gỡ khóa khi chưa tái khám, sau khi hồi phục và sau khi có đợt khóa mới. Kiểm tra lịch đã hủy không tự quay lại. Thử sửa phiếu sau 24 giờ và thêm ghi chú.
- [ ] Thử lịch quá hạn và hoàn tất một lịch có chu kỳ. Kiểm tra chỉ có một kỳ kế tiếp. Đăng nhập lại bằng HLV, quản lý và chủ ngựa để kiểm tra các nút chỉ dành cho bác sĩ đã được ẩn.
- [ ] Tạo mẫu A, nhận ngựa thứ nhất và đổi sang mẫu B trước khi nhận ngựa thứ hai. Hoàn tất trễ mũi đầu của ngựa thứ nhất. Kiểm tra ngày mũi sau tính từ ngày thực hiện theo mẫu A. Ngựa thứ hai dùng mẫu B.
- [ ] Thử một khu có ba ngựa, trong đó một ngựa chưa có lịch. Kiểm tra đủ ba dòng và đúng ô khi chuyển ngựa sang khu khác. Thử lịch tiêm và tẩy giun rơi vào Chủ nhật, kiểm tra hạn chuyển về thứ Bảy và việc kiểm tra móng Chủ nhật vẫn xuất hiện.
