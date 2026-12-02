package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.entity.Notification;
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

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    @Transactional
    public void notify(User user, String title, String content, String link) {
        notificationRepository.save(Notification.builder()
                .user(user).title(title).content(content).link(link)
                .createdAt(LocalDateTime.now()).build());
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
