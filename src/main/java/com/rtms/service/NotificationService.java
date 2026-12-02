package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Thông báo trong hệ thống. Người làm: BE1. BE2, BE3 gọi notify / notifyRole.
 * notify và notifyRole tạm thời không làm gì để luồng của người khác không bị chặn.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    /** TODO BE1: lưu Notification cho một người. link ví dụ "/admissions/12". */
    @Transactional
    public void notify(User user, String title, String content, String link) {
    }

    /** TODO BE1: gửi cho mọi tài khoản đang hoạt động của role (userRepository.findByRole_CodeAndActiveTrue). */
    @Transactional
    public void notifyRole(RoleCode role, String title, String content, String link) {
    }

    /** TODO BE1: thông báo của tôi, mới nhất trước, phân trang. */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> myNotifications(AuthUser me, int page, int size) {
        throw ApiException.todo("BE1", "Danh sách thông báo");
    }

    /** TODO BE1 */
    @Transactional(readOnly = true)
    public long unreadCount(AuthUser me) {
        throw ApiException.todo("BE1", "Đếm thông báo chưa đọc");
    }

    /** TODO BE1: chỉ đánh dấu được thông báo của chính mình. */
    @Transactional
    public void markRead(AuthUser me, Long id) {
        throw ApiException.todo("BE1", "Đánh dấu đã đọc");
    }
}
