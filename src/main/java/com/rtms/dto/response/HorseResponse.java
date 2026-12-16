package com.rtms.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rtms.entity.Horse;
import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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
        Long reviewedById,
        boolean trainingLocked,
        String ownerName,
        String stallCode,
        String stableAreaName,
        ParentInfo sire,
        ParentInfo dam,
<<<<<<< HEAD
        /** Gói dịch vụ: BASIC hoặc ADVANCED (ngựa cũ chưa chọn gói được tính là ADVANCED). */
        String servicePackage,
        String servicePackageLabel
=======
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> warnings
>>>>>>> b3a7791 (update change date)
) {

    public record ParentInfo(Long id, String code, String name, String registrationNo,
                             HorseSex sex, LocalDate birthDate, boolean external) {}

    private static ParentInfo parent(Horse horse) {
        return horse == null ? null : new ParentInfo(horse.getId(), horse.getCode(), horse.getName(),
                horse.getRegistrationNo(), horse.getSex(), horse.getBirthDate(), horse.isExternal());
    }

    public static HorseResponse from(Horse h) {
        return from(h, null);
    }

    public static HorseResponse from(Horse h, List<String> warnings) {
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
                h.getRegistrationReviewedBy() == null ? null : h.getRegistrationReviewedBy().getId(),
                h.isTrainingLocked(),
                h.getOwner() == null ? null : h.getOwner().getFullName(),
                h.getStall() == null ? null : h.getStall().getCode(),
                h.getStall() == null ? null : h.getStall().getArea().getName(),
                parent(h.getSire()),
                parent(h.getDam()),
<<<<<<< HEAD
                h.effectivePackage().name(),
                h.effectivePackage().label()
=======
                warnings
>>>>>>> b3a7791 (update change date)
        );
    }
}
