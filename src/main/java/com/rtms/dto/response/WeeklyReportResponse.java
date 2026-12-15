package com.rtms.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Báo cáo tuần (thứ Hai - Chủ nhật) của một ngựa: buổi tập, cự ly đã tập, điểm đánh giá, chỉ số sinh tồn, cân nặng.
 * Chủ ngựa gói nâng cao xem được; nhân viên xem mọi ngựa.
 */
public record WeeklyReportResponse(Long horseId, String horseCode, String horseName, String servicePackage,
                                   LocalDate weekStart, LocalDate weekEnd,
                                   int sessionsPlanned, int sessionsDone, int sessionsCanceled, int sessionsMissed,
                                   int distanceDoneM, int lightDone, int mediumDone, int heavyDone, Double averageRating,
                                   int vitalsRecorded, Integer maxHeartRateBpm, BigDecimal maxTemperatureC,
                                   BigDecimal maxSpeedKmh, long thresholdAlerts, BigDecimal weightKg) {}
