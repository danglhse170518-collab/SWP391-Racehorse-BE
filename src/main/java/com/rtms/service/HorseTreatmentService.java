package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.dto.response.HorseMedicalHistoryResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.MedicalFollowup;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.Severity;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;

@Service
@RequiredArgsConstructor
public class HorseTreatmentService {
    private static final Set<HealthStatus> FOLLOW_UP_STATUSES =
            Set.of(HealthStatus.MONITORING, HealthStatus.INJURED, HealthStatus.QUARANTINE);

    private final HorseRepository horses;
    private final java.time.Clock clock;
    private final RaceEntryService raceEntries;
    private final MedicalRecordRepository exams;
    private final UserRepository users;
    private final AuditLogService audit;
    private final IncidentService incidents;
    private final NotificationService notifications;
    private final EmergencyTrainingLockService emergencyLocks;
    private final TrainingLockService locks;
    private final PrescriptionService prescriptions;
    private final TreatmentMonitoringService monitoring;
    private final InjuryCheckService injuryChecks;
    private final CostEntryService costs;

    public static final List<String> INJURY_LOCATIONS = List.of(
            "Đầu", "Cổ", "Vai", "Ngực", "Lưng", "Bụng", "Hông", "Chân trước", "Chân sau",
            "Chân trước bên trái", "Chân trước bên phải", "Chân sau bên trái", "Chân sau bên phải",
            "Móng", "Đuôi", "Khác");

    public record TreatmentHorse(Long id, String code, String name, HealthStatus healthStatus, boolean trainingLocked) {}

    @Transactional(readOnly = true)
    public PageResponse<TreatmentHorse> queue(Long vetId, int page, int size) {
        return PageResponse.of(horses.findTreatmentQueue(vetId, FOLLOW_UP_STATUSES, pageRequest(page, size)),
                horse -> new TreatmentHorse(horse.getId(), horse.getCode(), horse.getName(), horse.getHealthStatus(), horse.isTrainingLocked()));
    }

    @Transactional(readOnly = true)
    public PageResponse<HorseMedicalHistoryResponse> history(Long id, int page, int size) {
        horses.findById(id).filter(horse -> !horse.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        return PageResponse.of(exams.findByHorse_IdAndExamTypeOrderByExamDateDescIdDesc(
                id, ExamType.FOLLOW_UP, pageRequest(page, size)), HorseMedicalHistoryResponse::from);
    }

    // Both writers hold the horse row lock until the follow-up transaction commits.
    static void requireFollowUpAvailable(MedicalRecordRepository records, Long horseId, java.time.LocalDate date) {
        if (records.existsByHorse_IdAndExamTypeAndExamDateGreaterThanEqualAndExamDateLessThan(
                horseId, ExamType.FOLLOW_UP, date.atStartOfDay(), date.plusDays(1).atStartOfDay())) {
            throw ApiException.conflict("Ngựa đã có phiếu tái khám hôm nay.");
        }
    }

    public record Examination(HorseMedicalHistoryResponse exam, EmergencyTrainingLockService.Result lock) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Examination examineIncident(Long incidentId, AuthUser me, TreatmentExamRequest request) {
        var incident = incidents.lockIncident(incidentId);
        if (incident.getStatus() != IncidentStatus.IN_PROGRESS) {
            throw ApiException.conflict("Chỉ khám sự cố đã tiếp nhận và chưa đóng.");
        }
        if (!incident.getHandledBy().getId().equals(me.id())) {
            throw ApiException.forbidden("Chỉ bác sĩ đã tiếp nhận mới được lập bệnh án cho sự cố này.");
        }
        if (Boolean.TRUE.equals(request.recovered())) {
            throw ApiException.badRequest("Chỉ xác nhận hồi phục trong lần tái khám.");
        }
        if (request.symptoms() == null || request.symptoms().isBlank()) {
            throw ApiException.badRequest("Vui lòng ghi triệu chứng khi khám sự cố.");
        }
        Horse horse = activeHorse(incident.getHorse().getId());
        var result = saveExam(horse, me, request, incidentId, LocalDateTime.now(clock));
        // Phản hồi cho Groom chỉ gồm tình trạng và lưu ý chăm sóc, không gửi đơn hoặc chẩn đoán.
        String feedback = "Đã khám và lập bệnh án số " + result.exam().id() + ". Tình trạng: "
                + result.exam().healthStatus().label() + ".";
        if (result.lock() != null) feedback += " Đã khóa tập. Lý do: " + lockReason(request) + ".";
        else if (locks.isLocked(horse)) feedback += " Ngựa vẫn đang khóa tập.";
        if (request.followUpDate() != null) feedback += " Tái khám ngày " + CareAccess.date(request.followUpDate()) + ".";
        if (request.careWarning() != null && !request.careWarning().isBlank()) {
            feedback += " Lưu ý của bác sĩ: " + request.careWarning().strip();
        }
        incidents.close(me, incidentId, feedback);
        var primary = horse.getVet();
        if (primary != null && !primary.getId().equals(me.id())) {
            var exam = result.exam();
            String summary = incident.getHandledBy().getFullName() + " đã khám " + horse.getName()
                    + " (bệnh án #" + exam.id() + "). Tình trạng: " + exam.healthStatus().label() + ".";
            if (request.followUpDate() != null) summary += " Tái khám ngày " + CareAccess.date(request.followUpDate()) + ".";
            if ((request.medicines() != null && !request.medicines().isEmpty())
                    || (request.prescription() != null && !request.prescription().isBlank())) {
                summary += " Đã kê đơn, xem chi tiết trong bệnh án.";
            }
            summary += " Chẩn đoán: " + exam.diagnosis();
            if (summary.length() > 1000) {
                int cut = Character.isHighSurrogate(summary.charAt(998)) ? 998 : 999;
                summary = summary.substring(0, cut) + "…";
            }
            if (primary.isActive() && primary.getRole().getCode() == com.rtms.entity.enums.RoleCode.VETERINARIAN) {
                notifications.notify(primary, "Bàn giao theo dõi sau khám sự cố", summary, "/vet/incidents/" + incidentId);
            } else {
                notifications.notifyRole(com.rtms.entity.enums.RoleCode.CLUB_MANAGER, "Cần phân công bác sĩ theo dõi",
                        "Bác sĩ phụ trách ngựa " + horse.getName() + " không khả dụng.", "/manager/incidents/" + incidentId);
            }
        }
        return result;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HorseMedicalHistoryResponse record(Long id, AuthUser me, TreatmentExamRequest request) {
        Horse horse = activeHorse(id);
        CareAccess.requirePrimaryVet(horse, me.id());
        if (!needsFollowUp(horse) && !locks.isLocked(horse)) {
            throw ApiException.conflict("Ngựa không có đợt theo dõi điều trị đang mở.");
        }
        if (request.recovered() == null) throw ApiException.badRequest("Vui lòng chọn kết quả tái khám.");
        if (request.recovered() && !needsFollowUp(horse)
                && exams.findFirstByHorse_IdOrderByExamDateDescIdDesc(id)
                    .map(MedicalRecord::getRecovered).orElse(false)) {
            throw ApiException.conflict("Đã có phiếu xác nhận hồi phục. Vui lòng gỡ khóa huấn luyện.");
        }
        monitoring.requireAppointmentDue(id);
        var examAt = LocalDateTime.now(clock);
        requireFollowUpAvailable(exams, id, examAt.toLocalDate());
        var result = saveExam(horse, me, request, null, examAt);
        if (request.clearance() != null) {
            var clearance = request.clearance();
            injuryChecks.clearance(id, me.id(), clearance.check(), clearance.planId());
            emergencyLocks.lift(id, me.id(), clearance.reason());
        }
        return result.exam();
    }

    private Horse activeHorse(Long id) {
        Horse horse = horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.conflict("Chỉ khám cho ngựa đang ở trung tâm.");
        }
        return horse;
    }

    private static String lockReason(TreatmentExamRequest request) {
        if (request.lockReason() != null && !request.lockReason().isBlank()) return request.lockReason().strip();
        if (request.severity() == Severity.SEVERE) return "Chấn thương nặng";
        throw ApiException.badRequest("Vui lòng nhập lý do khóa huấn luyện.");
    }

    private Examination saveExam(Horse horse, AuthUser me, TreatmentExamRequest request, Long incidentId,
                                 LocalDateTime examAt) {
        if (incidentId == null && request.careWarning() != null && !request.careWarning().isBlank()) {
            throw ApiException.badRequest("Chỉ gửi lưu ý cho người báo khi khám sự cố.");
        }
        List<String> locations = injuryLocations(request.injuryLocation(), request.injuryLocations());
        boolean recovered = Boolean.TRUE.equals(request.recovered());
        if (recovered && (request.severity() != null || !locations.isEmpty() || request.placeLock() || request.followUpDate() != null)) {
            throw ApiException.badRequest("Phiếu xác nhận hồi phục không được kèm chấn thương mới, khóa hoặc hẹn tái khám.");
        }
        requireInjuryDetails(locations, request.severity());
        boolean placeLock = request.severity() == Severity.SEVERE || request.placeLock();
        String reason = placeLock ? lockReason(request) : null;
        HealthStatus previous = horse.getHealthStatus();
        HealthStatus status = conclusion(horse, request, incidentId != null, placeLock);
        if (request.clearance() != null && (incidentId != null || !recovered || !locks.isLocked(horse))) {
            throw ApiException.badRequest("Chỉ xác nhận mở khóa khi tái khám kết luận đã hồi phục và ngựa đang bị khóa.");
        }
        var labels = DailyHealthCheckService.additionalLabels(request.groomChecklist());
        if (!labels.isEmpty() && request.followUpDate() == null) {
            throw ApiException.badRequest("Cần hẹn ngày tái khám khi chỉ định Groom theo dõi.");
        }
        boolean continuing = !recovered && (status != HealthStatus.ELIGIBLE || placeLock || locks.isLocked(horse));
        if (continuing && request.followUpDate() == null) {
            // Lịch chuyên môn cách ngày chỉ áp dụng cho ca chưa có lịch hẹn.
            var previousExam = monitoring.latest(horse.getId());
            boolean interval = request.monitoring() != null
                    && request.monitoring().mode() == com.rtms.entity.TreatmentMonitoringPlan.Mode.INTERVAL;
            if (incidentId != null || !interval || previousExam != null && previousExam.getFollowUpDate() != null) {
                throw ApiException.badRequest("Cần chọn ngày tái khám khi tiếp tục theo dõi.");
            }
        }
        monitoring.validateDate(request.followUpDate());
        var vet = users.findById(me.id()).orElseThrow();
        ExamType type = incidentId == null ? ExamType.FOLLOW_UP : ExamType.INCIDENT;
        MedicalRecord exam = MedicalRecord.builder()
                .examType(type).incidentId(incidentId).horse(horse).vet(vet).examDate(examAt)
                .diagnosis(request.diagnosis().strip()).prescription(request.prescription())
                .treatmentPlan(request.treatmentPlan()).weightKg(request.weightKg()).examFee(request.examFee())
                .symptoms(request.symptoms())
                .severity(request.severity()).followUpDate(request.followUpDate())
                .recovered(type == ExamType.FOLLOW_UP ? recovered : null).healthStatusAfter(status).build();
        exam.setInjuryLocations(locations);
        exam.setGroomChecklist(new ArrayList<>(labels));
        exams.save(exam);
        if (recovered) exams.clearAppointmentOnRecovery(exam);
        horse.setTreatmentFollowUp(!recovered && (status != HealthStatus.ELIGIBLE || request.followUpDate() != null));
        horse.setHealthStatus(status);
        if (request.weightKg() != null) horse.setWeightKg(request.weightKg());
        prescriptions.dispense(exam, request.medicines());
        costs.record(horse, CostCategory.MEDICAL, exam.getExamFee(), "EXAM", exam.getId(),
                type.label(), exam.getExamDate().toLocalDate());
        EmergencyTrainingLockService.Result lock = null;
        if (placeLock && !locks.isLocked(horse)) {
            lock = emergencyLocks.placeForExam(exam, reason);
        } else {
            raceEntries.cancelForMedicalRestriction(horse);
        }
        monitoring.save(exam, request.monitoring());
        // A new incident matters even if another condition already required monitoring.
        notifications.notifyOwnerOfIllness(exam, incidentId == null ? previous : null, "/horses/" + horse.getId());
        audit.log(vet, recovered ? "HORSE_TREATMENT_RECOVERY" : "HORSE_TREATMENT_EXAM",
                "medical_records", exam.getId(), horse.getCode());
        return new Examination(HorseMedicalHistoryResponse.from(exam), lock);
    }

    private HealthStatus conclusion(Horse horse, TreatmentExamRequest request, boolean initial, boolean placeLock) {
        if (Boolean.TRUE.equals(request.recovered())) return HealthStatus.ELIGIBLE;
        if (horse.getHealthStatus() == HealthStatus.QUARANTINE) return HealthStatus.QUARANTINE;
        if (request.severity() != null) {
            return request.severity() == Severity.MILD ? HealthStatus.MONITORING : HealthStatus.INJURED;
        }
        if (initial && !needsFollowUp(horse) && !locks.isLocked(horse) && !placeLock) {
            if (request.healthStatus() == HealthStatus.ELIGIBLE || request.healthStatus() == HealthStatus.MONITORING) {
                return request.healthStatus();
            }
            throw ApiException.badRequest("Nếu không có chấn thương, chọn Đủ điều kiện hoặc Theo dõi.");
        }
        return horse.getHealthStatus() == HealthStatus.INJURED ? HealthStatus.INJURED : HealthStatus.MONITORING;
    }

    static List<String> injuryLocations(String first, List<String> locations) {
        if (locations == null) locations = first == null ? List.of() : List.of(first);
        if (first != null && (locations.isEmpty() || !first.equals(locations.getFirst()))) {
            throw ApiException.badRequest("Vị trí chấn thương chính phải là vị trí đầu tiên trong danh sách.");
        }
        var seen = new HashSet<String>();
        for (String location : locations) {
            if (location == null || !INJURY_LOCATIONS.contains(location)) {
                throw ApiException.badRequest("Vui lòng chọn vị trí trong danh mục chấn thương.");
            }
            if (!seen.add(location)) {
                throw ApiException.badRequest("Không chọn trùng vị trí chấn thương.");
            }
        }
        return locations;
    }

    private static void requireInjuryDetails(List<String> locations, Severity severity) {
        if (severity != null && locations.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn vị trí chấn thương.");
        }
        if (severity == null && !locations.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn mức độ chấn thương.");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public HorseMedicalHistoryResponse edit(Long id, AuthUser user, TreatmentExamRequest.Edit request) {
        MedicalRecord exam = exams.lockById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy bệnh án."));
        if (exam.getExamType() == ExamType.FOLLOW_UP) CareAccess.requirePrimaryVet(exam.getHorse(), user.id());
        if (!exam.getVet().getId().equals(user.id())) {
            throw ApiException.forbidden("Chỉ bác sĩ lập phiếu mới được sửa bệnh án.");
        }
        if (!LocalDateTime.now(clock).isBefore(exam.getExamDate().plusHours(24))) {
            throw ApiException.conflict("Đã hết 24 giờ chỉnh sửa. Vui lòng thêm ghi chú theo dõi.");
        }
        if (request.diagnosis() != null) {
            if (request.diagnosis().isBlank()) throw ApiException.badRequest("Vui lòng nhập chẩn đoán.");
            exam.setDiagnosis(request.diagnosis().strip());
        }
        if (request.symptoms() != null) {
            if (exam.getIncidentId() != null && request.symptoms().isBlank()) {
                throw ApiException.badRequest("Vui lòng ghi triệu chứng khi khám sự cố.");
            }
            exam.setSymptoms(request.symptoms().strip());
        }
        if (request.treatmentPlan() != null) exam.setTreatmentPlan(request.treatmentPlan().strip());
        if (request.followUpDate() != null) {
            monitoring.validateDate(request.followUpDate());
            if (Boolean.TRUE.equals(exam.getRecovered())) throw ApiException.conflict("Đã xác nhận hồi phục.");
            if (!request.followUpDate().equals(exam.getFollowUpDate())) {
                Horse horse = activeHorse(exam.getHorse().getId());
                requireLatest(horse, exam);
                exam.setFollowUpDate(request.followUpDate());
                horse.setTreatmentFollowUp(true);
            }
        }
        if (request.injuryLocation() != null || request.injuryLocations() != null) {
            var locations = injuryLocations(request.injuryLocation(), request.injuryLocations());
            if (Boolean.TRUE.equals(exam.getRecovered()) && !locations.isEmpty()) {
                throw ApiException.badRequest("Phiếu xác nhận hồi phục không được kèm chấn thương mới.");
            }
            if (request.injuryLocations() == null && exam.getInjuryLocation() != null) {
                // FE cũ chỉ sửa vị trí đầu tiên, không làm mất các vị trí còn lại.
                var current = new ArrayList<>(exam.getInjuryLocations());
                current.removeFirst();
                current.remove(request.injuryLocation());
                current.addFirst(request.injuryLocation());
                locations = current;
            }
            exam.setInjuryLocations(locations);
        }
        if (request.severity() != null && request.severity() != exam.getSeverity()) {
            updateSeverity(exam, request.severity());
            notifications.notifyOwnerOfIllness(exam, null, "/horses/" + exam.getHorse().getId());
        }
        if (exam.getExamType() != ExamType.ROUTINE || exam.getSeverity() != null) {
            requireInjuryDetails(exam.getInjuryLocations(), exam.getSeverity());
        }
        audit.log(exam.getVet(), "MEDICAL_RECORD_EDIT", "medical_records", id, exam.getDiagnosis());
        return HorseMedicalHistoryResponse.from(exam);
    }

    private void requireLatest(Horse horse, MedicalRecord exam) {
        if (!exams.findFirstByHorse_IdOrderByExamDateDescIdDesc(horse.getId()).orElseThrow().getId().equals(exam.getId())) {
            throw ApiException.conflict("Đã có lần khám mới hơn. Hãy thêm ghi chú theo dõi.");
        }
    }

    private void updateSeverity(MedicalRecord exam, Severity severity) {
        if (Boolean.TRUE.equals(exam.getRecovered()) || exam.getExamType() == ExamType.ADMISSION
                || exam.getInjuryLocation() == null) {
            throw ApiException.conflict("Chỉ sửa mức độ trên phiếu khám chấn thương có vị trí và chưa hồi phục.");
        }
        Horse horse = activeHorse(exam.getHorse().getId());
        requireLatest(horse, exam);
        exam.setSeverity(severity);
        if (horse.getHealthStatus() != HealthStatus.QUARANTINE) {
            horse.setHealthStatus(severity == Severity.MILD ? HealthStatus.MONITORING : HealthStatus.INJURED);
        }
        horse.setTreatmentFollowUp(true);
        exam.setHealthStatusAfter(horse.getHealthStatus());
        if (severity == Severity.SEVERE && !locks.isLocked(horse)) {
            emergencyLocks.placeForExam(exam, "Chấn thương nặng");
        } else {
            raceEntries.cancelForMedicalRestriction(horse);
        }
    }

    @Transactional
    public HorseMedicalHistoryResponse addNote(Long id, AuthUser user, String text) {
        MedicalRecord exam = exams.lockById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy bệnh án."));
        CareAccess.requirePrimaryVet(exam.getHorse(), user.id());
        var vet = users.getReferenceById(user.id());
        exam.getNotes().add(MedicalFollowup.builder().record(exam).vet(vet).note(text.strip())
                .createdAt(LocalDateTime.now(clock)).build());
        exams.flush();
        audit.log(vet, "MEDICAL_NOTE_ADD", "medical_records", id, "Thêm ghi chú theo dõi");
        return HorseMedicalHistoryResponse.from(exam);
    }

    public record StallHealth(Long horseId, String name, String code, String area, String stall,
                              HealthStatus healthStatus, boolean trainingLocked) {}

    @Transactional(readOnly = true)
    public List<StallHealth> healthMap() {
        return horses.findHorsesInActiveStalls().stream().map(h -> new StallHealth(h.getId(), h.getName(), h.getCode(),
                h.getStall().getArea().getName(), h.getStall().getCode(), h.getHealthStatus(), h.isTrainingLocked())).toList();
    }

    public static boolean needsFollowUp(Horse horse) {
        return horse.getTreatmentFollowUp() != null
                ? horse.getTreatmentFollowUp()
                : horse.getHealthStatus() != null && FOLLOW_UP_STATUSES.contains(horse.getHealthStatus());
    }

    private static PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("Trang phải từ 0, kích thước trang từ 1 đến 100.");
        }
        return PageRequest.of(page, size, Sort.by("id").ascending());
    }
}
