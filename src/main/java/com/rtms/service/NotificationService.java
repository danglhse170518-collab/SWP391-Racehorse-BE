package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.entity.Notification;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;

    @org.springframework.beans.factory.annotation.Value("${FRONTEND_URL:}")
    private String frontendUrl;

    /**
     * BR-32: các thông báo về cảnh báo vượt ngưỡng, khoá huấn luyện, sự cố, phê duyệt và nhắc việc được gửi kèm email.
     * Nhận diện theo tiêu đề để không phải sửa từng chỗ gọi; thêm loại thông báo mới cần email thì thêm vào đây.
     */
    static final List<String> EMAIL_TITLE_PREFIXES = List.of(
            // Cảnh báo vượt ngưỡng
            "Cảnh báo chỉ số vượt ngưỡng",
            // Khoá huấn luyện
            "Ngựa bị khóa huấn luyện", "Đã gỡ khóa huấn luyện", "Khoá huấn luyện",
            // Sự cố
            "Sự cố KHẨN", "Sự cố mới", "Báo tình trạng", "Bác sĩ đã nhận xử lý sự cố", "Sự cố đã được xử lý",
            // Phê duyệt
            "Khẩu phần mới", "Khẩu phần đã được duyệt", "Khẩu phần bị trả lại",
            "Phiếu yêu cầu vật tư mới", "Phiếu yêu cầu đã được duyệt", "Phiếu yêu cầu bị từ chối",
            "Chủ ngựa đã duyệt", "Chủ ngựa từ chối", "Hồ sơ nhập chuồng mới", "Hồ sơ ngựa",
            "Ngựa đã được nhận vào câu lạc bộ", "Đã hẹn ngày đưa ngựa đến", "Đã đổi ngày đưa ngựa đến", "Đã giữ chỗ ô chuồng",
            // Nhắc việc
            "Việc chăm sóc quá hạn", "Lịch chăm sóc dự phòng", "Lịch khám định kỳ", "Cần nhập chỉ số sinh tồn",
            "Kho bị lệch", "Sắp hết ", "Hao hụt vượt mức",
            // Phí gói
            "Đã nhận thanh toán phí gói");
    static final List<String> EMAIL_TITLE_PARTS = List.of(
            " được đăng ký giải ", "sắp hết hạn", "bỏ lỡ buổi tập", "chưa có giáo án");

    static boolean shouldEmail(String title) {
        if (title == null) return false;
        return EMAIL_TITLE_PREFIXES.stream().anyMatch(title::startsWith)
                || EMAIL_TITLE_PARTS.stream().anyMatch(title::contains);
    }

    /** Called in the exam transaction, after the vet has recorded a finding. */
    void notifyOwnerOfIllness(MedicalRecord exam, HealthStatus previous, String link) {
        var horse = exam.getHorse();
        var status = exam.getHealthStatusAfter();
        if (horse.getOwner() == null || status == null || status == HealthStatus.ELIGIBLE || status == previous) return;
        String finding = switch (status) {
            case INJURED -> "bị chấn thương";
            case QUARANTINE -> "cần cách ly";
            default -> "cần được theo dõi sức khỏe";
        };
        String message = "Bác sĩ xác nhận ngựa " + horse.getName() + " " + finding + ".";
        if (horse.isTrainingLocked()) message += " Ngựa đang tạm dừng huấn luyện.";
        if (exam.getFollowUpDate() != null) message += " Hẹn tái khám ngày " + CareAccess.date(exam.getFollowUpDate()) + ".";
        notify(horse.getOwner(), "Cập nhật sức khỏe ngựa", message, link);
    }

    @Transactional
    public void notify(User user, String title, String content, String link) {
        notificationRepository.save(Notification.builder()
                .user(user).title(title).content(content).link(link)
                .createdAt(LocalDateTime.now()).build());
        if (shouldEmail(title)) email(user, title, content, link);
    }

    /** Gửi sau khi transaction commit (EmailService); bỏ qua tài khoản demo không có hộp thư thật. */
    private void email(User user, String title, String content, String link) {
        String to = user == null ? null : user.getEmail();
        if (to == null || to.endsWith(".local") || to.endsWith(".test")) return;
        String url = frontendUrl == null || frontendUrl.isBlank() || link == null ? null
                : frontendUrl.replaceAll("/+$", "") + (link.startsWith("/") ? link : "/" + link);
        emailService.send(to, "[RTMS] " + title, (content == null ? "" : content)
                + (url == null ? "" : "\n\nXem chi tiết: " + url)
                + "\n\nEmail tự động từ hệ thống RTMS, vui lòng không trả lời.");
    }

    /** Gửi cho mọi tài khoản đang hoạt động của một role (ví dụ tất cả bác sĩ thú y). */
    @Transactional
    public void notifyRole(RoleCode role, String title, String content, String link) {
        userRepository.findByRole_CodeAndActiveTrue(role).forEach(u -> notify(u, title, content, link));
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> myNotifications(AuthUser me, int page, int size) {
        return PageResponse.of(notificationRepository.findByUser_IdOrderByIdDesc(me.id(),
                PageRequest.of(page, Math.min(size, 100))), NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public long unreadCount(AuthUser me) {
        return notificationRepository.countByUser_IdAndReadFalse(me.id());
    }

    @Transactional
    public void markRead(AuthUser me, Long id) {
        Notification n = notificationRepository.findById(id)
                .filter(x -> x.getUser().getId().equals(me.id()))
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy thông báo."));
        n.setRead(true);
    }
}
