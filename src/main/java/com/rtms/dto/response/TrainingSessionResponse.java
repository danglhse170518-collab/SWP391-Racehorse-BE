package com.rtms.dto.response;

import com.rtms.entity.SessionVideo;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.Surface;
import com.rtms.entity.enums.VitalsStatus;
import com.rtms.entity.enums.WorkoutType;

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
                                      LocalDate sessionDate, LocalTime startTime, LocalTime endTime, Integer distanceM, String volume, WorkoutType workoutType,
                                      Surface surface, String surfaceName, SessionIntensity intensity, String intensityName,
                                      Long groomId, String groomName, SessionStatus status, String statusName,
                                      Integer rating, String trainerComment, LocalDateTime evaluatedAt,
                                      LocalDateTime completedAt, String cancelReason, List<String> videoUrls,
                                      List<String> warnings, List<WarningDetail> warningDetails, Integer heartRateBpm, BigDecimal temperatureC,
                                      BigDecimal speedKmh, LocalDateTime vitalsRecordedAt, ShiftType shift,
                                      LocalDateTime canceledAt, String canceledByName, boolean videosLocked,
                                      Integer respiratoryRate, BigDecimal weightKg, VitalsStatus vitalsStatus,
                                      LocalDateTime vitalsDeadline, String completionNote, String completedByName) {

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
        return of(s, warnings, vitals, hideResults, videosLocked, null, null, true);
    }

    /**
     * vitalsStatus/vitalsDeadline do presenter tính (null khi che hoặc buổi chưa xong); hideInternal che ghi chú hoàn thành
     * và người xác nhận (chủ ngựa không thấy).
     */
    public static TrainingSessionResponse of(TrainingSession s, List<String> warnings, VitalSign vitals, boolean hideResults,
                                             boolean videosLocked, VitalsStatus vitalsStatus, LocalDateTime vitalsDeadline,
                                             boolean hideInternal) {
        return of(s, warnings, List.of(), vitals, hideResults, videosLocked, vitalsStatus, vitalsDeadline, hideInternal);
    }

    /** warningDetails đi cùng warnings cùng thứ tự (mã cố định và dữ liệu đã dùng để tính). */
    public static TrainingSessionResponse of(TrainingSession s, List<String> warnings, List<WarningDetail> warningDetails,
                                             VitalSign vitals, boolean hideResults, boolean videosLocked,
                                             VitalsStatus vitalsStatus, LocalDateTime vitalsDeadline, boolean hideInternal) {
        var horse = s.getPlan().getHorse();
        boolean hasVitals = vitals != null && !hideResults;
        return new TrainingSessionResponse(s.getId(), s.getPlan().getId(), horse.getId(), horse.getCode(), horse.getName(),
                s.getSessionDate(), s.getStartTime(), s.getEndTime(), s.getDistanceM(), s.getVolume(), s.getWorkoutType(), s.getSurface(),
                s.getSurface().getDisplayName(), s.getIntensity(), s.getIntensity().label(),
                s.getGroom() == null ? null : s.getGroom().getId(), s.getGroom() == null ? null : s.getGroom().getFullName(),
                s.getStatus(), s.getStatus().label(), hideResults ? null : s.getRating(),
                hideResults ? null : s.getTrainerComment(), s.getEvaluatedAt(),
                s.getCompletedAt(), s.getCancelReason(),
                hideResults || videosLocked ? List.of() : s.getVideos().stream().map(SessionVideo::getVideoUrl).toList(), warnings, warningDetails,
                hasVitals ? vitals.getHeartRateBpm() : null, hasVitals ? vitals.getTemperatureC() : null,
                hasVitals ? vitals.getSpeedKmh() : null, hasVitals ? vitals.getRecordedAt() : null,
                s.getShift(), s.getCanceledAt(), canceledByName(s), videosLocked && !hideResults && !s.getVideos().isEmpty(),
                hasVitals ? vitals.getRespiratoryRate() : null, hasVitals ? vitals.getWeightKg() : null,
                hideResults ? null : vitalsStatus, hideResults ? null : vitalsDeadline,
                hideInternal ? null : s.getCompletionNote(),
                hideInternal || s.getCompletedBy() == null ? null : s.getCompletedBy().getFullName());
    }

    /** Người huỷ: tên người dùng, hoặc "Hệ thống" khi huỷ tự động; buổi huỷ trước khi có cột này thì không rõ (null). */
    private static String canceledByName(TrainingSession s) {
        if (s.getStatus() != SessionStatus.CANCELED || s.getCanceledAt() == null) return null;
        return s.getCanceledBy() == null ? "Hệ thống" : s.getCanceledBy().getFullName();
    }
}
