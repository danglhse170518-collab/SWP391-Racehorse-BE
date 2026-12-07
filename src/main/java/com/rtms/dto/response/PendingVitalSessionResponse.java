package com.rtms.dto.response;

import com.rtms.entity.TrainingSession;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Buổi tập đang chờ bác sĩ nhập chỉ số; {@code deadline} là hạn cuối nhập (24 giờ sau khi xong). */
public record PendingVitalSessionResponse(Long sessionId, Long horseId, String horseName, LocalDate sessionDate,
                                          String intensity, LocalDateTime completedAt, LocalDateTime deadline) {

    public static PendingVitalSessionResponse from(TrainingSession s, LocalDateTime deadline) {
        var horse = s.getPlan().getHorse();
        return new PendingVitalSessionResponse(s.getId(), horse.getId(), horse.getName(), s.getSessionDate(),
                s.getIntensity().label(), s.getCompletedAt(), deadline);
    }
}
