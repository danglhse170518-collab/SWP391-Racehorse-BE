package com.rtms.dto.response;

import com.rtms.entity.Horse;
import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record HorseResponse(
        Long id,
        String code,
        String name,
        String photoUrl,
        HorseBreed breed,
        LocalDate birthDate,
        HorseSex sex,
        String color,
        String microchipId,
        String registrationNo,
        Long sireId,
        Long damId,
        boolean external,
        Long ownerId,
        BigDecimal weightKg,
        String declaredMedicalHistory,
        HealthStatus healthStatus,
        LifeStatus lifeStatus,
        Long trainerId,
        Long vetId,
        Integer stallId,
        LocalDateTime createdAt,
        HorseRegistrationStatus registrationStatus,
        String reviewReason,
        LocalDateTime reviewedAt,
        Long reviewedById
) {

    public static HorseResponse from(Horse h) {
        return new HorseResponse(
                h.getId(),
                h.getCode(),
                h.getName(),
                h.getPhotoUrl(),
                h.getBreed(),
                h.getBirthDate(),
                h.getSex(),
                h.getColor(),
                h.getMicrochipId(),
                h.getRegistrationNo(),
                h.getSire() == null ? null : h.getSire().getId(),
                h.getDam() == null ? null : h.getDam().getId(),
                h.isExternal(),
                h.getOwner() == null ? null : h.getOwner().getId(),
                h.getWeightKg(),
                h.getDeclaredMedicalHistory(),
                h.getHealthStatus(),
                h.getLifeStatus(),
                h.getTrainer() == null ? null : h.getTrainer().getId(),
                h.getVet() == null ? null : h.getVet().getId(),
                h.getStall() == null ? null : h.getStall().getId(),
                h.getCreatedAt(),
                h.getRegistrationStatus() == null ? HorseRegistrationStatus.APPROVED : h.getRegistrationStatus(),
                h.getRegistrationReviewReason(),
                h.getRegistrationReviewedAt(),
                h.getRegistrationReviewedBy() == null ? null : h.getRegistrationReviewedBy().getId()
        );
    }
}
