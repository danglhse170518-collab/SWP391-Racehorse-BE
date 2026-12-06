package com.rtms.dto.response;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.HealthStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TreatmentExamResponse(Long id, String vetName, LocalDateTime examDate, HealthStatus healthStatus,
                                    String diagnosis, String prescription, String treatmentPlan, BigDecimal weightKg) {
    public static TreatmentExamResponse from(MedicalRecord exam) {
        return new TreatmentExamResponse(exam.getId(), exam.getVet().getFullName(), exam.getExamDate(),
                exam.getHealthStatusAfter(), exam.getDiagnosis(), exam.getPrescription(),
                exam.getTreatmentPlan(), exam.getWeightKg());
    }
}
