package com.rtms.dto.response;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record TreatmentExamResponse(Long id, String vetName, LocalDateTime examDate, HealthStatus healthStatus,
                                    String diagnosis, String prescription, String treatmentPlan, BigDecimal weightKg,
                                    String symptoms, String injuryLocation, Severity severity, LocalDate followUpDate) {
    public static TreatmentExamResponse from(MedicalRecord exam) {
        return new TreatmentExamResponse(exam.getId(), exam.getVet().getFullName(), exam.getExamDate(),
                exam.getHealthStatusAfter(), exam.getDiagnosis(), exam.getPrescription(),
                exam.getTreatmentPlan(), exam.getWeightKg(), exam.getSymptoms(), exam.getInjuryLocation(),
                exam.getSeverity(), exam.getFollowUpDate());
    }
}
