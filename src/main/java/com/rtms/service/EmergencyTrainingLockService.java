package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.TrainingLock;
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
        var now = LocalDateTime.now();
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
        var lock = locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet).placedAt(LocalDateTime.now())
                .reason(detail).build());
        horse.setTrainingLocked(true);
        raceEntries.cancelForMedicalRestriction(horse);
        int canceled = sessions.cancelDemandingSessions(horseId, detail);
        List<Long> inProgress = sessions.inProgressSessionIds(horseId);
        List<String> warnings = inProgress.isEmpty() ? List.of()
                : List.of("Ngựa đang trong buổi tập. Vui lòng kiểm tra và dừng tập nếu cần.");
        if ((canceled == 0 || !warnings.isEmpty()) && horse.getTrainer() != null) {
            notifications.notify(horse.getTrainer(), "Ngựa bị khóa huấn luyện", horse.getName() + ": " + detail + " " + String.join(" ", warnings),
                    "/training/horses/" + horseId);
        }
        audit.log(vet, "TRAINING_LOCK_EMERGENCY", "horses", horseId, detail);
        return new Result(horseId, true, lock.getId(), record.getId(), canceled, 0, inProgress, warnings);
    }

    public Result lift(Long horseId, Long vetId, String reason) {
        Horse horse = horse(horseId);
        var open = locks.findByHorse_IdAndLiftedAtIsNull(horseId);
        if (open.isEmpty() && !horse.isTrainingLocked()) throw ApiException.conflict("Ngựa chưa bị khóa huấn luyện.");
        MedicalRecord recovery = records.findFirstByHorse_IdOrderByExamDateDescIdDesc(horseId)
                .filter(exam -> exam.getExamType() == ExamType.FOLLOW_UP && Boolean.TRUE.equals(exam.getRecovered()))
                .filter(exam -> horse.getHealthStatus() == HealthStatus.ELIGIBLE && !HorseTreatmentService.needsFollowUp(horse))
                .filter(exam -> open.stream().allMatch(lock -> !exam.getExamDate().isBefore(lock.getPlacedAt())
                        && exam.getId() > lock.getRecord().getId()))
                .orElseThrow(() -> ApiException.conflict("Cần tái khám xác nhận hồi phục sau lần đặt khóa gần nhất."));
        injuryChecks.requireClearance(horseId);
        var vet = users.getReferenceById(vetId);
        var now = LocalDateTime.now();
        sessions.cancelDemandingSessions(horseId, "Ngựa bị khóa huấn luyện.");
        open.forEach(lock -> {
            lock.setLiftedAt(now);
            lock.setLiftedBy(vet);
            lock.setLiftReason(reason.strip());
            lock.setRecoveryRecord(recovery);
        });
        horse.setTrainingLocked(false);
        String title = "Đã gỡ khóa huấn luyện cho " + horse.getName();
        String content = "Bác sĩ đã xác nhận hồi phục. Giáo án tiếp theo bắt đầu bằng giai đoạn Hồi phục.";
        if (horse.getTrainer() != null) notifications.notify(horse.getTrainer(), title, content, "/training/horses/" + horseId);
        if (horse.getOwner() != null) notifications.notify(horse.getOwner(), title, content, "/horses/" + horseId);
        audit.log(vet, "TRAINING_LOCK_LIFT", "horses", horseId, reason.trim());
        return new Result(horseId, false, null, null, 0, 0, List.of(), List.of());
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
