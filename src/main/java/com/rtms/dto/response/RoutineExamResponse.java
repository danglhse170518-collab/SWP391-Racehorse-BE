package com.rtms.dto.response;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.HealthStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record RoutineExamResponse(Long id, Long horseId, Long vetId, String vetName, LocalDateTime examDate,
                                  HealthStatus healthStatus, BigDecimal weightKg, String note,
                                  LocalDate scheduledFor, Integer stallId, BigDecimal examFee,
                                  String injuryLocation, List<String> injuryLocations) {
    public static RoutineExamResponse from(MedicalRecord exam) {
        return new RoutineExamResponse(exam.getId(), exam.getHorse().getId(), exam.getVet().getId(),
                exam.getVet().getFullName(), exam.getExamDate(), exam.getHealthStatusAfter(),
                exam.getWeightKg(), exam.getDiagnosis(), exam.getRoutineScheduledFor(),
                exam.getRoutineStall() == null ? null : exam.getRoutineStall().getId(), exam.getExamFee(),
                exam.getInjuryLocation(), exam.getInjuryLocations());
    }
}
