package com.rtms.dto.response;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.SessionIntensity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Thể trạng huấn luyện của một ngựa: các buổi đã tập gần nhất kèm chỉ số và điểm đánh giá. */
public record HorseFitnessResponse(Long horseId, String horseCode, String horseName, HealthStatus healthStatus,
                                   String healthStatusName, boolean trainingLocked, long openAlertCount,
                                   List<SessionFitness> recentSessions) {

    /** Một buổi đã tập; các trường chỉ số là null nếu bác sĩ chưa nhập. */
    public record SessionFitness(Long sessionId, LocalDate sessionDate, SessionIntensity intensity, String intensityName,
                                 Integer distanceM, Integer rating, String trainerComment, Integer heartRateBpm,
                                 BigDecimal temperatureC, LocalDateTime vitalsRecordedAt) {
    }
}
