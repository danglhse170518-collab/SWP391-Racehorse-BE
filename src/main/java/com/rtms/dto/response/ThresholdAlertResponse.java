package com.rtms.dto.response;

import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.enums.AlertMetric;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cảnh báo chỉ số vượt ngưỡng (BR-17). */
public record ThresholdAlertResponse(Long id, Long vitalSignId, Long sessionId, Long horseId, String horseCode,
                                     String horseName, AlertMetric metric, String metricName, BigDecimal value,
                                     BigDecimal threshold, String unit, LocalDateTime recordedAt, boolean handled,
                                     Long handledById, String handledByName, LocalDateTime handledAt, Long createdBy) {

    public static ThresholdAlertResponse from(ThresholdAlert a) {
        var v = a.getVitalSign();
        return new ThresholdAlertResponse(a.getId(), v.getId(), v.getSession() == null ? null : v.getSession().getId(),
                a.getHorse().getId(), a.getHorse().getCode(), a.getHorse().getName(), a.getMetric(),
                a.getMetric().label(), a.getValue(), a.getThreshold(), a.getMetric().unit(), v.getRecordedAt(),
                a.getHandledAt() != null, a.getHandledBy() == null ? null : a.getHandledBy().getId(),
                a.getHandledBy() == null ? null : a.getHandledBy().getFullName(), a.getHandledAt(), a.getCreatedBy());
    }
}
