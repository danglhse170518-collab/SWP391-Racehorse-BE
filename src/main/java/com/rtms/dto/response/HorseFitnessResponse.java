package com.rtms.dto.response;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.SessionIntensity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Thể trạng huấn luyện của một ngựa: các buổi đã tập gần nhất kèm chỉ số và điểm đánh giá, cùng cân nặng hiện tại
 * và vài lần cân gần nhất (các trường cân nặng là null/rỗng nếu ngựa chưa có cân nặng).
 * admissionWeightKg/admissionWeightDate: cân nặng và ngày nhập trại ghi trong hồ sơ ngựa, luôn trả khi có cân nhập trại,
 * tách khỏi weightHistory (không bị đẩy ra dù đã có cân sau tập hoặc khi khám). Ngày null nếu chưa rõ ngày nhập trại.
 */
public record HorseFitnessResponse(Long horseId, String horseCode, String horseName, HealthStatus healthStatus,
                                   String healthStatusName, boolean trainingLocked, long openAlertCount,
                                   List<SessionFitness> recentSessions,
                                   BigDecimal currentWeightKg, LocalDate currentWeightDate, String currentWeightSource,
                                   String currentWeightSourceName, BigDecimal weightChangeKg, BigDecimal weightChangePct,
                                   List<WeightReading> weightHistory,
                                   BigDecimal admissionWeightKg, LocalDate admissionWeightDate) {

    /** Một lần cân (mới nhất trước trong danh sách). source: VITAL_SIGN, MEDICAL_EXAM hoặc ADMISSION. */
    public record WeightReading(LocalDate date, BigDecimal weightKg, String source, String sourceName) {
    }

    /** Một buổi đã tập; các trường chỉ số là null nếu bác sĩ chưa nhập. */
    public record SessionFitness(Long sessionId, LocalDate sessionDate, SessionIntensity intensity, String intensityName,
                                 Integer distanceM, Integer rating, String trainerComment, Integer heartRateBpm,
                                 BigDecimal temperatureC, LocalDateTime vitalsRecordedAt,
                                 com.rtms.entity.enums.VitalsStatus vitalsStatus) {
    }
}
