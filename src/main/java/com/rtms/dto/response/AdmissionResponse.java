package com.rtms.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rtms.entity.AdmissionDocument;
import com.rtms.entity.AdmissionRescheduleRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.User;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.ExamQueueStage;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.QueueReason;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Hồ sơ nhập chuồng. statusLabel là chữ tiếng Việt để hiển thị (SRS: không hiện mã trạng thái).
 * Danh sách (summary) không kèm documents và exam.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdmissionResponse(
        Long id,
        AdmissionStatus status,
        String statusLabel,
        HorseInfo horse,
        OwnerInfo owner,
        LocalDateTime submittedAt,
        String commitmentVersion,
        Long commitmentConfirmedBy,
        LocalDateTime commitmentConfirmedAt,
        String returnReason,
        LocalDate arrivalDate,
        com.rtms.entity.enums.ShiftType shiftType,
        Long assignedVetId,
        String assignedVetName,
        RescheduleRequestInfo rescheduleRequest,
        boolean dossierApproved,
        boolean papersChecked,
        ReservedStallInfo reservedStall,
        ExamInfo exam,
        ExamQueueStage examStage,
        LocalDateTime decidedAt,
        String decisionReason,
        List<DocumentInfo> documents,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        QueueInfo queue,
        List<String> warnings,
        List<PreviousRaceInfo> previousRaces
) {

    /** Chi tiết hồ sơ kèm các cuộc đua trước (bác sĩ đọc trước khi khám, BR-53). */
    public static AdmissionResponse detail(HorseAdmission a, Integer queuePosition, List<String> warnings,
                                           List<com.rtms.entity.PreviousRaceRecord> races) {
        return detail(a, queuePosition, warnings, races, false);
    }

    public static AdmissionResponse detail(HorseAdmission a, Integer queuePosition, List<String> warnings,
                                           List<com.rtms.entity.PreviousRaceRecord> races, boolean includeRescheduleRequest) {
        return build(a, true, queuePosition, warnings, races, null, includeRescheduleRequest);
    }

    public static AdmissionResponse appointment(HorseAdmission a) {
        return detail(a, null, null, null, true);
    }

    /** Thông tin hàng chờ ô chuồng (BR-56); chỉ có khi hồ sơ đang chờ. */
    public record ReservedStallInfo(Integer id, String code) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RescheduleRequestInfo(String reason, LocalDateTime requestedAt, AdmissionRescheduleRequest.Status status,
                                        LocalDateTime resolvedAt, String resolutionReason) {
        private static RescheduleRequestInfo from(AdmissionRescheduleRequest request) {
            return request == null ? null : new RescheduleRequestInfo(request.getReason(), request.getRequestedAt(),
                    request.getStatus(), request.getResolvedAt(), request.getResolutionReason());
        }
    }

    public record QueueInfo(Integer position, String reason, String reasonLabel, LocalDateTime queuedAt,
                            LocalDateTime confirmRequestedAt) {}

    public static AdmissionResponse from(HorseAdmission a, Integer queuePosition, List<String> warnings) {
        return build(a, true, queuePosition, warnings, null);
    }

    public static AdmissionResponse summary(HorseAdmission a, Integer queuePosition) {
        return build(a, false, queuePosition, null, null, null, true);
    }

    public static AdmissionResponse examQueueItem(HorseAdmission a) {
        ExamQueueStage stage = a.getExamRecord() == null
                ? ExamQueueStage.WAITING_EXAM : ExamQueueStage.WAITING_CONCLUSION;
        return build(a, false, null, null, null, stage, false);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HorseInfo(Long id, String code, String name, LocalDate birthDate, HorseSex sex, String color,
                            String microchipId, String registrationNo, ParentInfo sire, ParentInfo dam,
                            HealthStatus healthStatus, LifeStatus lifeStatus, String stallCode,
                            LocalDate admittedAt, BigDecimal weightKg, String breed, String breedLabel,
                            String photoUrl, String declaredMedicalHistory) {}

    public record PreviousRaceInfo(Long id, String raceName, LocalDate raceDate, String racecourse, Integer distanceM,
                                   Integer finishPosition, BigDecimal prizeAmount) {}

    public record ParentInfo(Long id, String code, String name, String registrationNo, boolean external) {}

    public record OwnerInfo(Long id, String fullName, String email, String phone) {}

    public record ExamInfo(Long id, String vetName, LocalDateTime examDate, String symptoms, String diagnosis,
                           HealthStatus healthStatus, Boolean fitForTraining, BigDecimal examFee,
                           Boolean approvedForAdmission, BigDecimal weightKg,
                           HorseMedicalHistoryResponse.AdmissionHealth admissionHealth) {}

    public record DocumentInfo(Long id, DocumentType docType, String originalName, String contentType,
                               LocalDateTime uploadedAt) {}

    public static AdmissionResponse from(HorseAdmission a) {
        return build(a, true, null, null, null);
    }

    public static AdmissionResponse summary(HorseAdmission a) {
        return summary(a, null);
    }

    private static AdmissionResponse build(HorseAdmission a, boolean detail, Integer queuePosition, List<String> warnings,
                                           List<com.rtms.entity.PreviousRaceRecord> races) {
        return build(a, detail, queuePosition, warnings, races, null, false);
    }

    private static AdmissionResponse build(HorseAdmission a, boolean detail, Integer queuePosition, List<String> warnings,
                                           List<com.rtms.entity.PreviousRaceRecord> races, ExamQueueStage examStage,
                                           boolean includeRescheduleRequest) {
        Horse h = a.getHorse();
        User o = h.getOwner();
        MedicalRecord m = detail ? a.getExamRecord() : null;
        return new AdmissionResponse(
                a.getId(), a.getStatus(),
                progressLabel(a),
                new HorseInfo(h.getId(), h.getCode(), h.getName(), h.getBirthDate(), h.getSex(), h.getColor(),
                        h.getMicrochipId(), h.getRegistrationNo(), parent(h.getSire()), parent(h.getDam()),
                        h.getHealthStatus(), h.getLifeStatus(), h.getStall() == null ? null : h.getStall().getCode(),
                        h.getAdmittedAt(), h.getWeightKg(),
                        h.getBreed() == null ? null : h.getBreed().name(),
                        h.getBreed() == null ? null : h.getBreed().label(),
                        h.getPhotoUrl(), detail ? h.getDeclaredMedicalHistory() : null),
                o == null ? null : new OwnerInfo(o.getId(), o.getFullName(), o.getEmail(), o.getPhone()),
                a.getSubmittedAt(), a.getCommitmentVersion(), a.getCommitmentConfirmedBy(),
                a.getCommitmentConfirmedAt(), a.getReturnReason(), a.getArrivalDate(), a.getShiftType(),
                a.getAssignedVet() == null ? null : a.getAssignedVet().getId(),
                a.getAssignedVet() == null ? null : a.getAssignedVet().getFullName(),
                includeRescheduleRequest ? RescheduleRequestInfo.from(a.getRescheduleRequest()) : null,
                a.isDossierApproved(), a.isPapersChecked(),
                a.getReservedStall() == null ? null : new ReservedStallInfo(a.getReservedStall().getId(), a.getReservedStall().getCode()),
                m == null ? null : new ExamInfo(m.getId(), m.getVet().getFullName(), m.getExamDate(), m.getSymptoms(),
                        m.getDiagnosis(), m.getHealthStatusAfter(), m.getFitForTraining(), m.getExamFee(),
                        m.getApprovedForAdmission(), m.getWeightKg(), HorseMedicalHistoryResponse.AdmissionHealth.from(m)),
                examStage, a.getDecidedAt(), a.getDecisionReason(),
                detail ? a.getDocuments().stream().map(AdmissionResponse::document).toList() : null,
                a.getCreatedAt(), a.getUpdatedAt(),
                a.getStatus() != AdmissionStatus.WAITING_STALL ? null : new QueueInfo(queuePosition,
                        a.getQueueReason() == null ? null : a.getQueueReason().name(),
                        a.getQueueReason() == null ? null : a.getQueueReason().label(),
                        a.getQueuedAt(), null),
                warnings == null || warnings.isEmpty() ? null : warnings,
                races == null ? null : races.stream().map(r -> new PreviousRaceInfo(r.getId(), r.getRaceName(),
                        r.getRaceDate(), r.getRacecourse(), r.getDistanceM(), r.getFinishPosition(),
                        r.getPrizeAmount())).toList());
    }

    private static ParentInfo parent(Horse p) {
        return p == null ? null : new ParentInfo(p.getId(), p.getCode(), p.getName(), p.getRegistrationNo(), p.isExternal());
    }

    private static DocumentInfo document(AdmissionDocument d) {
        return new DocumentInfo(d.getId(), d.getDocType(), d.getOriginalName(), d.getContentType(), d.getUploadedAt());
    }

    private static String progressLabel(HorseAdmission a) {
        if (a.getStatus() == AdmissionStatus.SUBMITTED && a.isDossierApproved()) {
            return "Đã duyệt hồ sơ · Chờ hẹn khám";
        }
        if (a.getStatus() == AdmissionStatus.WAITING_STALL && a.getQueueReason() == QueueReason.NO_STAFF) {
            return "Đang chờ nhân sự";
        }
        return statusLabel(a.getStatus());
    }

    public static String statusLabel(AdmissionStatus s) {
        return switch (s) {
            case WAITING_STALL, CANCELLED -> s.label();
            case DRAFT -> "Nháp";
            case SUBMITTED -> "Đã nộp";
            case RETURNED -> "Bị trả lại";
            case SCHEDULED -> "Đã hẹn ngày đến";
            case ADMITTED -> "Đã nhận vào chuồng";
            case REJECTED -> "Bị từ chối";
        };
    }
}
