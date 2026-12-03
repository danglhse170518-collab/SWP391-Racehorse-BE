package com.rtms.service;

import com.rtms.entity.Notification;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    @Transactional
    public void notify(User user, String title, String content, String link) {
        notificationRepository.save(Notification.builder()
                .user(user).title(title).content(content).link(link).build());
    }

    /** Gửi cho mọi tài khoản đang hoạt động của một role (ví dụ tất cả bác sĩ thú y). */
    @Transactional
    public void notifyRole(RoleCode role, String title, String content, String link) {
        userRepository.findByRole_CodeAndActiveTrue(role).forEach(u -> notify(u, title, content, link));
    }
}
