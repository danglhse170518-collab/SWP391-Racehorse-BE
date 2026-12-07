package com.rtms.dto.response;

import com.rtms.entity.Notification;

import java.time.LocalDateTime;

public record NotificationResponse(Long id, String title, String content, String link, boolean read,
                                   LocalDateTime createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getTitle(), n.getContent(), n.getLink(), n.isRead(),
                n.getCreatedAt());
    }
}
