package com.rtms.dto.response;

import com.rtms.entity.SessionVideo;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.Surface;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** Một buổi tập. warnings chỉ có khi vừa thêm/dời buổi lệch giáo án mẫu; buổi vẫn được lưu. */
public record TrainingSessionResponse(Long id, Long planId, Long horseId, String horseCode, String horseName,
                                      LocalDate sessionDate, LocalTime startTime, LocalTime endTime, Integer distanceM, String volume,
                                      Surface surface, String surfaceName, SessionIntensity intensity, String intensityName,
                                      Long groomId, String groomName, SessionStatus status, String statusName,
                                      Integer rating, String trainerComment, LocalDateTime evaluatedAt,
                                      LocalDateTime completedAt, String cancelReason, List<String> videoUrls,
                                      List<String> warnings) {

    public static TrainingSessionResponse from(TrainingSession s) {
        return from(s, List.of());
    }

    public static TrainingSessionResponse from(TrainingSession s, List<String> warnings) {
        var horse = s.getPlan().getHorse();
        return new TrainingSessionResponse(s.getId(), s.getPlan().getId(), horse.getId(), horse.getCode(), horse.getName(),
                s.getSessionDate(), s.getStartTime(), s.getEndTime(), s.getDistanceM(), s.getVolume(), s.getSurface(),
                s.getSurface().getDisplayName(), s.getIntensity(), s.getIntensity().label(),
                s.getGroom() == null ? null : s.getGroom().getId(), s.getGroom() == null ? null : s.getGroom().getFullName(),
                s.getStatus(), s.getStatus().label(), s.getRating(), s.getTrainerComment(), s.getEvaluatedAt(),
                s.getCompletedAt(), s.getCancelReason(),
                s.getVideos().stream().map(SessionVideo::getVideoUrl).toList(), warnings);
    }
}
