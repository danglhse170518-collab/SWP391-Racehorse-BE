package com.rtms.service;

import com.rtms.entity.Horse;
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
        var lock = locks.save(TrainingLock.builder().horse(horse).record(record).placedBy(vet).placedAt(now)
                .reason(detail).build());
        horse.setTrainingLocked(true);
        int blocked = sessions.blockDemandingSessions(horseId, detail);
        List<Long> inProgress = sessions.inProgressSessionIds(horseId);
        List<String> warnings = inProgress.isEmpty() ? List.of()
                : List.of("Ngựa đang có buổi tập đang thực hiện. Vui lòng kiểm tra và dừng tập nếu cần.");
        if ((blocked == 0 || !warnings.isEmpty()) && horse.getTrainer() != null) {
            notifications.notify(horse.getTrainer(), "Ngựa bị khóa huấn luyện", horse.getName() + ": " + detail + " " + String.join(" ", warnings),
                    "/training/horses/" + horseId);
        }
        audit.log(vet, "TRAINING_LOCK_EMERGENCY", "horses", horseId, detail);
        return new Result(horseId, true, lock.getId(), record.getId(), 0, blocked, inProgress, warnings);
    }

    public Result lift(Long horseId, Long vetId, String reason) {
        Horse horse = horse(horseId);
        var open = locks.findByHorse_IdAndLiftedAtIsNull(horseId);
        if (open.isEmpty() && !horse.isTrainingLocked()) throw ApiException.conflict("Ngựa chưa bị khóa huấn luyện.");
        var vet = users.getReferenceById(vetId);
        var now = LocalDateTime.now();
        open.forEach(lock -> {
            lock.setLiftedAt(now);
            lock.setLiftedBy(vet);
        });
        horse.setTrainingLocked(false);
        sessions.resumeBlockedSessions(horseId);
        audit.log(vet, "TRAINING_LOCK_LIFT", "horses", horseId, reason.trim());
        return new Result(horseId, false, null, null, 0, 0, List.of(), List.of());
    }

    private Horse horse(Long id) {
        return horses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }
}
