package com.rtms.dto.response;

import com.rtms.entity.VitalSign;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Chỉ số sinh tồn đã lưu và các cảnh báo nó vừa tạo ra (rỗng nếu trong ngưỡng). */
public record VitalSignResponse(Long id, Long sessionId, Long horseId, String horseName, Long recordedById,
                                String recordedByName, Integer heartRateBpm, Integer respiratoryRate,
                                BigDecimal temperatureC, BigDecimal speedKmh, BigDecimal weightKg,
                                LocalDateTime recordedAt, List<ThresholdAlertResponse> alerts) {

    public static VitalSignResponse from(VitalSign v, List<ThresholdAlertResponse> alerts) {
        var horse = v.getSession().getPlan().getHorse();
        return new VitalSignResponse(v.getId(), v.getSession().getId(), horse.getId(), horse.getName(),
                v.getRecordedBy().getId(), v.getRecordedBy().getFullName(), v.getHeartRateBpm(), v.getRespiratoryRate(),
                v.getTemperatureC(), v.getSpeedKmh(), v.getWeightKg(), v.getRecordedAt(), alerts);
    }
}
