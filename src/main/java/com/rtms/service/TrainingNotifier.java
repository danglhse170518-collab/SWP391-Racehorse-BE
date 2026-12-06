package com.rtms.service;

import com.rtms.entity.User;
import com.rtms.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Gửi thông báo cho job và đề xuất của Flow 02 nhưng không gửi lại cùng tiêu đề cho cùng người kể từ một thời điểm. */
@Component
@RequiredArgsConstructor
public class TrainingNotifier {

    private final NotificationService notificationService;
    private final NotificationRepository notifications;

    /** @return true nếu đã gửi, false nếu đã có thông báo cùng tiêu đề kể từ {@code since} */
    public boolean notifyOnce(User user, String title, String content, String link, LocalDateTime since) {
        if (user == null) return false;
        if (notifications.existsByUser_IdAndTitleAndCreatedAtAfter(user.getId(), title, since)) return false;
        notificationService.notify(user, title, content, link);
        return true;
    }
}
