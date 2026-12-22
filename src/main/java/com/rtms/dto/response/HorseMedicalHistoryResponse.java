package com.rtms.dto.response;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record HorseMedicalHistoryResponse(
        Long id, ExamType examType, LocalDateTime examDate, String vetName,
        BigDecimal weightKg, HealthStatus healthStatus, Boolean fitForTraining,
        String diagnosis, String prescription, String treatmentPlan,
        String symptoms, String injuryLocation, List<String> injuryLocations, Severity severity, LocalDate followUpDate,
        Long incidentId, Boolean recovered, BigDecimal examFee, Long vetId,
        List<Medicine> medicines, List<Note> notes, AdmissionHealth admissionHealth, List<String> groomChecklist) {

/** prescriptionId, giờ uống, đợt thuốc: để xem lịch cho thuốc (GET /api/horses/{id}/medication-doses). */
    public record Medicine(Integer supplyId, String name, String unit, BigDecimal quantity,
                           String dosage, Integer durationDays, String instructions, Long prescriptionId,
                           Integer dosesPerDay, BigDecimal doseQuantity, List<java.time.LocalTime> doseTimes,
                           LocalDate startDate, LocalDate endDate) {}
    public record Note(Long id, String vetName, String note, LocalDateTime createdAt) {}
    public record AdmissionHealth(Integer heartRateBpm, Integer respiratoryRate, BigDecimal temperatureC,
                                  LocalDate lastVaccinationDate, LocalDate lastDewormingDate, LocalDate lastFarrierDate) {
        public static AdmissionHealth from(MedicalRecord exam) {
            if (exam.getExamType() != ExamType.ADMISSION) return null;
            VitalSign vital = exam.getVitals().isEmpty() ? null : exam.getVitals().getFirst();
            return new AdmissionHealth(vital == null ? null : vital.getHeartRateBpm(),
                    vital == null ? null : vital.getRespiratoryRate(), vital == null ? null : vital.getTemperatureC(),
                    exam.getLastVaccinationDate(), exam.getLastDewormingDate(), exam.getLastFarrierDate());
        }
    }

    public static HorseMedicalHistoryResponse from(MedicalRecord exam) {
        var medicines = exam.getMedicines().stream().map(p -> new Medicine(p.getSupply().getId(),
                p.getSupply().getName(), p.getSupply().getUnit(), p.getQuantity(), p.getDosage(),
                p.getDurationDays(), p.getInstructions(), p.getId(), p.getDosesPerDay(), p.getDoseQuantity(),
                p.getDosesPerDay() == null ? List.of() : com.rtms.service.CareTaskService.doseTimes(p.getDosesPerDay()),
                p.getStartDate(), p.getEndDate())).toList();
        var notes = exam.getNotes().stream().map(n -> new Note(n.getId(), n.getVet().getFullName(),
                n.getNote(), n.getCreatedAt())).toList();
        return new HorseMedicalHistoryResponse(exam.getId(), exam.getExamType(), exam.getExamDate(),
                exam.getVet().getFullName(), exam.getWeightKg(), exam.getHealthStatusAfter(), exam.getFitForTraining(),
                exam.getDiagnosis(), exam.getPrescription(), exam.getTreatmentPlan(), exam.getSymptoms(),
                exam.getInjuryLocation(), exam.getInjuryLocations(), exam.getSeverity(), exam.getFollowUpDate(), exam.getIncidentId(),
                exam.getRecovered(), exam.getExamFee(), exam.getVet().getId(), medicines, notes, AdmissionHealth.from(exam),
                List.copyOf(exam.getGroomChecklist()));
    }
}
