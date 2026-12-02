package com.rtms.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Hồ sơ nhập chuồng. Các trường *Label là chữ tiếng Việt để hiển thị (BR-35).
 * Bản tóm tắt (danh sách) không kèm giấy tờ, cuộc đua trước và kết quả khám.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdmissionResponse(
        Long id,
        AdmissionStatus status,
        String statusLabel,
        HorseInfo horse,
        OwnerInfo owner,
        LocalDateTime submittedAt,
        String returnReason,
        LocalDate arrivalDate,
        boolean papersChecked,
        ExamInfo exam,
        LocalDateTime decidedAt,
        String decisionReason,
        List<DocumentInfo> documents
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HorseInfo(Long id, String code, String name, String photoUrl,
                            HorseBreed breed, String breedLabel, LocalDate birthDate,
                            HorseSex sex, String sexLabel, String color, String microchipId, String registrationNo,
                            ParentInfo sire, ParentInfo dam, String declaredMedicalHistory,
                            List<PreviousRaceInfo> previousRaces,
                            HealthStatus healthStatus, String healthStatusLabel, LifeStatus lifeStatus,
                            String stallCode, LocalDate admittedAt, BigDecimal weightKg) {}

    public record ParentInfo(Long id, String code, String name, String registrationNo, boolean external) {}

    public record PreviousRaceInfo(Long id, String raceName, LocalDate raceDate, String racecourse,
                                   Integer distanceM, Integer finishPosition, BigDecimal prizeAmount) {}

    public record OwnerInfo(Long id, String fullName, String email, String phone) {}

    public record ExamInfo(Long id, String vetName, LocalDateTime examDate, String symptoms, String diagnosis,
                           String treatmentPlan, HealthStatus healthStatus, String healthStatusLabel,
                           BigDecimal examFee) {}

    public record DocumentInfo(Long id, DocumentType docType, String docTypeLabel, String downloadUrl,
                               LocalDateTime uploadedAt) {}

    public static AdmissionResponse detail(HorseAdmission a) {
        return build(a, true);
    }

    public static AdmissionResponse summary(HorseAdmission a) {
        return build(a, false);
    }

    private static AdmissionResponse build(HorseAdmission a, boolean detail) {
        Horse h = a.getHorse();
        User o = h.getOwner();
        MedicalRecord m = detail ? a.getExamRecord() : null;
        String base = "/api/admissions/" + a.getId();
        HorseInfo horse = new HorseInfo(h.getId(), h.getCode(), h.getName(),
                h.hasPhoto() ? base + "/photo" : null,
                h.getBreed(), h.getBreed() == null ? null : h.getBreed().label(), h.getBirthDate(),
                h.getSex(), h.getSex().label(), h.getColor(), h.getMicrochipId(), h.getRegistrationNo(),
                parent(h.getSire()), parent(h.getDam()),
                detail ? h.getDeclaredMedicalHistory() : null,
                detail ? h.getPreviousRaces().stream().map(AdmissionResponse::race).toList() : null,
                h.getHealthStatus(), h.getHealthStatus() == null ? null : h.getHealthStatus().label(),
                h.getLifeStatus(), h.getStall() == null ? null : h.getStall().getCode(),
                h.getAdmittedAt(), h.getWeightKg());
        return new AdmissionResponse(
                a.getId(), a.getStatus(), a.getStatus().label(), horse,
                o == null ? null : new OwnerInfo(o.getId(), o.getFullName(), o.getEmail(), o.getPhone()),
                a.getSubmittedAt(), a.getReturnReason(), a.getArrivalDate(), a.isPapersChecked(),
                m == null ? null : new ExamInfo(m.getId(), m.getVet().getFullName(), m.getExamDate(),
                        m.getSymptoms(), m.getDiagnosis(), m.getTreatmentPlan(), m.getHealthStatusAfter(),
                        m.getHealthStatusAfter() == null ? null : m.getHealthStatusAfter().label(), m.getExamFee()),
                a.getDecidedAt(), a.getDecisionReason(),
                detail ? a.getDocuments().stream().map(d -> document(base, d)).toList() : null);
    }

    private static ParentInfo parent(Horse p) {
        return p == null ? null
                : new ParentInfo(p.getId(), p.getCode(), p.getName(), p.getRegistrationNo(), p.isExternal());
    }

    private static PreviousRaceInfo race(PreviousRaceRecord r) {
        return new PreviousRaceInfo(r.getId(), r.getRaceName(), r.getRaceDate(), r.getRacecourse(),
                r.getDistanceM(), r.getFinishPosition(), r.getPrizeAmount());
    }

    private static DocumentInfo document(String base, AdmissionDocument d) {
        return new DocumentInfo(d.getId(), d.getDocType(), d.getDocType().label(),
                base + "/documents/" + d.getId() + "/file", d.getUploadedAt());
    }
}
