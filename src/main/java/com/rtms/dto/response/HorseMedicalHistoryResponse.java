package com.rtms.dto.response;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record HorseMedicalHistoryResponse(Long id, ExamType examType, LocalDateTime examDate, String vetName,
                                         BigDecimal weightKg, HealthStatus healthStatus, Boolean fitForTraining,
                                         String diagnosis, String prescription, String treatmentPlan,
                                    String symptoms, String injuryLocation, Severity severity, LocalDate followUpDate) {
    public static HorseMedicalHistoryResponse from(MedicalRecord exam) {
        return new HorseMedicalHistoryResponse(exam.getId(), exam.getExamType(), exam.getExamDate(),
                exam.getVet().getFullName(), exam.getWeightKg(), exam.getHealthStatusAfter(), exam.getFitForTraining(),
                exam.getDiagnosis(), exam.getPrescription(), exam.getTreatmentPlan(), exam.getSymptoms(), exam.getInjuryLocation(),
                exam.getSeverity(), exam.getFollowUpDate());
    }
}
