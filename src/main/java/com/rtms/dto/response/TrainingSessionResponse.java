package com.rtms.dto.response;

import com.rtms.entity.SessionVideo;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.Surface;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Một buổi tập. warnings chỉ có khi vừa thêm/dời buổi lệch giáo án mẫu; buổi vẫn được lưu.
 * heartRateBpm, temperatureC, speedKmh, vitalsRecordedAt lấy từ lần nhập chỉ số mới nhất của bác sĩ (null khi chưa nhập).
 * distanceM là cự ly kế hoạch, chưa có quãng đường thực tế.
 */
public record TrainingSessionResponse(Long id, Long planId, Long horseId, String horseCode, String horseName,
                                      LocalDate sessionDate, LocalTime startTime, LocalTime endTime, Integer distanceM, String volume,
                                      Surface surface, String surfaceName, SessionIntensity intensity, String intensityName,
                                      Long groomId, String groomName, SessionStatus status, String statusName,
                                      Integer rating, String trainerComment, LocalDateTime evaluatedAt,
                                      LocalDateTime completedAt, String cancelReason, List<String> videoUrls,
                                      List<String> warnings, Integer heartRateBpm, BigDecimal temperatureC,
                                      BigDecimal speedKmh, LocalDateTime vitalsRecordedAt, ShiftType shift,
                                      LocalDateTime canceledAt, String canceledByName, boolean videosLocked) {

    /**
     * Dựng phản hồi. {@code hideResults} che điểm, nhận xét, video và chỉ số (dùng cho chủ ngựa khi buổi chưa được đánh giá);
     * nên gọi qua {@code TrainingSessionPresenter} để quy tắc che chỉ nằm một chỗ.
     */
    public static TrainingSessionResponse of(TrainingSession s, List<String> warnings, VitalSign vitals, boolean hideResults) {
        return of(s, warnings, vitals, hideResults, false);
    }

    /**
     * videosLocked: chủ ngựa gói cơ bản không xem video đánh giá (quyền lợi gói nâng cao); videoUrls rỗng, cờ này cho
     * giao diện biết buổi có video nhưng cần nâng gói.
     */
    public static TrainingSessionResponse of(TrainingSession s, List<String> warnings, VitalSign vitals, boolean hideResults,
                                             boolean videosLocked) {
        var horse = s.getPlan().getHorse();
        boolean hasVitals = vitals != null && !hideResults;
        return new TrainingSessionResponse(s.getId(), s.getPlan().getId(), horse.getId(), horse.getCode(), horse.getName(),
                s.getSessionDate(), s.getStartTime(), s.getEndTime(), s.getDistanceM(), s.getVolume(), s.getSurface(),
                s.getSurface().getDisplayName(), s.getIntensity(), s.getIntensity().label(),
                s.getGroom() == null ? null : s.getGroom().getId(), s.getGroom() == null ? null : s.getGroom().getFullName(),
                s.getStatus(), s.getStatus().label(), hideResults ? null : s.getRating(),
                hideResults ? null : s.getTrainerComment(), s.getEvaluatedAt(),
                s.getCompletedAt(), s.getCancelReason(),
                hideResults || videosLocked ? List.of() : s.getVideos().stream().map(SessionVideo::getVideoUrl).toList(), warnings,
                hasVitals ? vitals.getHeartRateBpm() : null, hasVitals ? vitals.getTemperatureC() : null,
                hasVitals ? vitals.getSpeedKmh() : null, hasVitals ? vitals.getRecordedAt() : null,
                s.getShift(), s.getCanceledAt(), canceledByName(s), videosLocked && !hideResults && !s.getVideos().isEmpty());
    }

    /** Người huỷ: tên người dùng, hoặc "Hệ thống" khi huỷ tự động; buổi huỷ trước khi có cột này thì không rõ (null). */
    private static String canceledByName(TrainingSession s) {
        if (s.getStatus() != SessionStatus.CANCELED || s.getCanceledAt() == null) return null;
        return s.getCanceledBy() == null ? "Hệ thống" : s.getCanceledBy().getFullName();
    }
}
