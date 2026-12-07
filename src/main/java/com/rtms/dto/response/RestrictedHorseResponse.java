package com.rtms.dto.response;

import com.rtms.entity.Horse;
import com.rtms.entity.enums.HealthStatus;

/** Ngựa đang không tập được đầy đủ: bị khoá huấn luyện, chấn thương hoặc cách ly. */
public record RestrictedHorseResponse(Long id, String code, String name, HealthStatus healthStatus, String healthStatusName,
                                      boolean trainingLocked) {

    public static RestrictedHorseResponse from(Horse h, boolean locked) {
        return new RestrictedHorseResponse(h.getId(), h.getCode(), h.getName(), h.getHealthStatus(),
                h.getHealthStatus() == null ? null : h.getHealthStatus().label(), locked);
    }
}
