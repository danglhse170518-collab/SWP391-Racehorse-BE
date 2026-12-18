package com.rtms.dto.response;

import com.rtms.entity.Horse;

import java.time.LocalDate;

/**
 * Ngựa Đang ở trung tâm, Đủ điều kiện nhưng chưa có giáo án đang áp dụng (BR-60). lastPlanEnd: ngày giáo án gần nhất
 * kết thúc. servicePackage/servicePackageLabel: gói đã ghi của ngựa; null = chưa rõ gói (luật vẫn coi là Nâng cao).
 */
public record UncoveredHorseResponse(Long horseId, String horseCode, String horseName, Long trainerId, String trainerName,
                                     LocalDate lastPlanEnd, String servicePackage, String servicePackageLabel) {

    public static UncoveredHorseResponse of(Horse h, LocalDate lastPlanEnd) {
        return new UncoveredHorseResponse(h.getId(), h.getCode(), h.getName(),
                h.getTrainer() == null ? null : h.getTrainer().getId(),
                h.getTrainer() == null ? null : h.getTrainer().getFullName(), lastPlanEnd,
                h.getServicePackage() == null ? null : h.getServicePackage().name(),
                h.getServicePackage() == null ? null : h.getServicePackage().label());
    }
}
