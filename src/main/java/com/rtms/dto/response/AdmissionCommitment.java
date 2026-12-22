package com.rtms.dto.response;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AdmissionCommitment(String title, String version, List<Row> rows, String buttonLabel) {
    public record Row(@NotBlank @Size(max = 100) String topic,
                      @NotBlank @Size(max = 2000) String owner,
                      @NotBlank @Size(max = 2000) String club) {}

    public static final String BUTTON = "Đã đọc và xác nhận";

    // Giữ nguyên bản gốc để tra cứu hồ sơ đã xác nhận 1.0. Các thay đổi sau đó được lưu thành bản mới.
    public static final AdmissionCommitment ORIGINAL = new AdmissionCommitment(
            "Cam kết tiếp nhận và chăm sóc ngựa giữa chủ ngựa và câu lạc bộ", "1.0", List.of(
            new Row("Thông tin và giấy tờ",
                    "Tôi cung cấp thông tin chính xác về ngựa, giấy tờ chứng minh quyền sở hữu hoặc quyền đại diện và thông báo khi có thay đổi.",
                    "CLB kiểm tra hồ sơ, thông báo kết quả tiếp nhận hoặc nêu rõ thông tin và giấy tờ cần bổ sung."),
            new Row("Khám và nhập chuồng",
                    "Tôi đưa ngựa đến đúng lịch, mang giấy tờ để đối chiếu và báo trước nếu cần đổi lịch.",
                    "CLB bố trí người tiếp nhận, tổ chức khám và thông báo kết quả trước khi xếp chuồng. Việc nộp hồ sơ chưa đồng nghĩa với việc ngựa được tiếp nhận."),
            new Row("Sức khỏe và phòng bệnh",
                    "Tôi khai đầy đủ tiền sử bệnh, lịch tiêm phòng, thuốc đang dùng, dị ứng và các dấu hiệu bất thường mà tôi biết.",
                    "CLB theo dõi sức khỏe, thực hiện biện pháp phòng bệnh và thông báo cho tôi khi ngựa cần khám, cách ly hoặc điều trị."),
            new Row("Chăm sóc và huấn luyện",
                    "Tôi thông báo nhu cầu ăn uống, tập luyện và các hạn chế riêng của ngựa. Tôi trao đổi với người phụ trách trước khi thay đổi chế độ chăm sóc.",
                    "CLB cung cấp thức ăn, nước uống, vệ sinh chuồng và tổ chức tập luyện theo gói đã thống nhất, phù hợp tình trạng sức khỏe của ngựa."),
            new Row("Xử lý tình huống khẩn cấp",
                    "Tôi duy trì số điện thoại liên hệ, cung cấp người liên hệ dự phòng nếu có và phản hồi sớm khi CLB thông báo sự cố.",
                    "CLB liên hệ bác sĩ thú y, thực hiện sơ cứu trong phạm vi chuyên môn, báo cho tôi sớm nhất có thể và ghi nhận diễn biến, biện pháp xử lý cùng chi phí."),
            new Row("Dịch vụ và thanh toán",
                    "Tôi kiểm tra bảng kê, thanh toán đúng hạn các khoản đã thỏa thuận và báo cho CLB khi có sai lệch.",
                    "CLB công khai giá dịch vụ, cung cấp bảng kê và trao đổi để tôi đồng ý trước khi thực hiện dịch vụ ngoài gói. Chi phí cấp cứu áp dụng theo thỏa thuận riêng nếu có."),
            new Row("An toàn và bảo mật",
                    "Tôi tuân thủ nội quy khi thăm ngựa, chỉ vào khu vực được phép và báo ngay cho nhân viên khi phát hiện nguy cơ mất an toàn.",
                    "CLB hướng dẫn nội quy, kiểm soát người ra vào khu chuồng và giới hạn quyền truy cập hồ sơ cho người có nhiệm vụ liên quan."),
            new Row("Kết thúc dịch vụ và bàn giao",
                    "Tôi thống nhất lịch nhận ngựa với CLB, cung cấp thông tin người nhận, đối chiếu chi phí và xác nhận việc bàn giao.",
                    "CLB kiểm tra người nhận, tổng hợp chi phí, bàn giao ngựa cùng giấy tờ đã nhận và cung cấp thông tin chăm sóc cần tiếp tục theo dõi.")
    ), BUTTON);
}
