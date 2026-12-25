package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.InjuryCheck;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.TrainingLock;
import com.rtms.entity.User;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.TrainingLockRepository;
import com.rtms.repository.UserRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class EmergencyTrainingLockService {
    private final HorseRepository horses;
    private final java.time.Clock clock;
    private final InjuryCheckService injuryChecks;
    private final RaceEntryService raceEntries;
    private final UserRepository users;
    private final MedicalRecordRepository records;
    private final TrainingLockRepository locks;
    private final TrainingSessionService sessions;
    private final AuditLogService audit;
    private final NotificationService notifications;

    public record Reason(@NotBlank @Size(max = 500) String reason) {}
    public record Result(Long horseId, boolean trainingLocked, Long lockId, Long medicalRecordId,
                         int canceledSessions, int blockedSessions, List<Long> inProgressSessionIds, List<String> warnings) {}

    public Result place(Long horseId, Long vetId, String reason) {
        Horse horse = horse(horseId);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.conflict("Chỉ khóa huấn luyện cho ngựa đang ở trang trại.");
        }
        if (horse.isTrainingLocked() || locks.existsByHorse_IdAndLiftedAtIsNull(horseId)) {
            throw ApiException.conflict("Ngựa đang bị khóa huấn luyện.");
        }
        var vet = users.getReferenceById(vetId);
        var now = LocalDateTime.now(clock);
        String detail = reason.trim();
        var record = records.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(now).diagnosis(detail).healthStatusAfter(horse.getHealthStatus()).fitForTraining(false).build());
        return placeForExam(record, detail);
    }

    // Cả hai đường đặt khóa đều đang giữ khóa ghi trên ngựa.
    Result placeForExam(MedicalRecord record, String detail) {
        Horse horse = record.getHorse();
        Long horseId = horse.getId();
        var vet = record.getVet();
        horse.setTreatmentFollowUp(true);
        var lock = locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet).placedAt(LocalDateTime.now(clock))
                .reason(detail).build());
        horse.setTrainingLocked(true);
        raceEntries.cancelForMedicalRestriction(horse);
        int canceled = sessions.cancelDemandingSessions(horseId, detail);
        List<Long> inProgress = sessions.inProgressSessionIds(horseId);
        List<String> warnings = inProgress.isEmpty() ? List.of()
                : List.of("Ngựa đang trong buổi tập. Dừng tập ngay và yêu cầu HLV hủy buổi.");
        if ((canceled == 0 || !warnings.isEmpty()) && horse.getTrainer() != null) {
            notifications.notify(horse.getTrainer(), "Ngựa bị khóa huấn luyện", horse.getName() + ": " + detail + " " + String.join(" ", warnings),
                    "/training/horses/" + horseId);
        }
        audit.log(vet, "TRAINING_LOCK_EMERGENCY", "horses", horseId, detail);
        return new Result(horseId, true, lock.getId(), record.getId(), canceled, 0, inProgress, warnings);
    }

    public Result lift(Long horseId, Long vetId, String reason) {
        Horse horse = horse(horseId);
        CareAccess.requirePrimaryVet(horse, vetId);
        var open = locks.findByHorse_IdAndLiftedAtIsNull(horseId);
        if (open.isEmpty() && !horse.isTrainingLocked()) throw ApiException.conflict("Ngựa chưa bị khóa huấn luyện.");
        var check = injuryChecks.requireClearance(horseId);
        requireNoNewerProblem(horse, open, check);
        var vet = users.getReferenceById(vetId);
        MedicalRecord recovery = records.findFirstByHorse_IdAndExamTypeInOrderByExamDateDescIdDesc(
                        horseId, List.of(ExamType.INCIDENT, ExamType.FOLLOW_UP))
                .filter(exam -> exam.getExamType() == ExamType.FOLLOW_UP && Boolean.TRUE.equals(exam.getRecovered()))
                .filter(exam -> horse.getHealthStatus() == HealthStatus.ELIGIBLE && !HorseTreatmentService.needsFollowUp(horse))
                .filter(exam -> open.stream().allMatch(lock -> !exam.getExamDate().isBefore(lock.getPlacedAt())
                        && exam.getId() > lock.getRecord().getId()))
                .orElseGet(() -> recordRecovery(horse, vet, check));
        var now = LocalDateTime.now(clock);
        int canceled = sessions.finishTrainingBeforeRecovery(horseId, now);
        open.forEach(lock -> {
            lock.setLiftedAt(now);
            lock.setLiftedBy(vet);
            lock.setLiftReason(reason.strip());
            lock.setRecoveryRecord(recovery);
        });
        records.clearAppointmentOnRecovery(recovery);
        horse.setTrainingLocked(false);
        String title = "Đã gỡ khóa huấn luyện cho " + horse.getName();
        String content = "Bác sĩ đã xác nhận hồi phục. Giáo án cũ đã đóng. HLV cần lập giáo án mới từ mẫu Hồi phục.";
        if (horse.getTrainer() != null) notifications.notify(horse.getTrainer(), title, content, "/training/horses/" + horseId);
        if (horse.getOwner() != null) notifications.notify(horse.getOwner(), title, content, "/horses/" + horseId);
        audit.log(vet, "TRAINING_LOCK_LIFT", "horses", horseId, reason.trim());
        return new Result(horseId, false, null, null, canceled, 0, List.of(), List.of());
    }

    /** Phiếu gỡ khóa chỉ có giá trị khi sau nó không có lần khám nào kết luận ngựa còn bệnh. */
    private void requireNoNewerProblem(Horse horse, List<TrainingLock> open, InjuryCheck check) {
        if (horse.getHealthStatus() == HealthStatus.ELIGIBLE && !HorseTreatmentService.needsFollowUp(horse)) return;
        records.findFirstByHorse_IdOrderByExamDateDescIdDesc(horse.getId())
                .filter(exam -> open.stream().allMatch(lock -> exam.getId() > lock.getRecord().getId()))
                .filter(exam -> exam.getExamDate().isAfter(check.getCheckedAt()))
                .ifPresent(exam -> {
                    throw ApiException.conflict("Có kết quả khám mới hơn phiếu gỡ khóa. Vui lòng lập lại phiếu gỡ khóa.");
                });
    }

    /** Phiếu gỡ khóa xác nhận luôn hồi phục: tự lưu bệnh án tái khám và kết thúc đợt điều trị, bác sĩ không phải lập phiếu thứ hai. */
    private MedicalRecord recordRecovery(Horse horse, User vet, InjuryCheck check) {
        var examAt = LocalDateTime.now(clock);
        HorseTreatmentService.requireFollowUpAvailable(records, horse.getId(), examAt.toLocalDate());
        String diagnosis = "Đã hồi phục. " + check.getNote();
        var exam = records.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.FOLLOW_UP)
                .examDate(examAt).diagnosis(diagnosis.substring(0, Math.min(1000, diagnosis.length())))
                .healthStatusAfter(HealthStatus.ELIGIBLE).recovered(true).build());
        horse.setHealthStatus(HealthStatus.ELIGIBLE);
        horse.setTreatmentFollowUp(false);
        audit.log(vet, "HORSE_TREATMENT_RECOVERY", "medical_records", exam.getId(), horse.getCode());
        return exam;
    }

    public record History(Long id, Long medicalRecordId, String reason, String placedBy, LocalDateTime placedAt,
                          String liftedBy, LocalDateTime liftedAt, String liftReason, Long recoveryRecordId) {}

    @Transactional(readOnly = true)
    public List<History> history(Long id, AuthUser user) {
        Horse horse = horses.findById(id).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        CareAccess.checkCanViewHorse(horse, user);
        return locks.findByHorse_IdOrderByPlacedAtDescIdDesc(id).stream().map(lock -> new History(
                lock.getId(), lock.getRecord().getId(), lock.getReason(), lock.getPlacedBy().getFullName(),
                lock.getPlacedAt(), lock.getLiftedBy() == null ? null : lock.getLiftedBy().getFullName(),
                lock.getLiftedAt(), lock.getLiftReason(),
                lock.getRecoveryRecord() == null ? null : lock.getRecoveryRecord().getId())).toList();
    }

    private Horse horse(Long id) {
        return horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }
}
