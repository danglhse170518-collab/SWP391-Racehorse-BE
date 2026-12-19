package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.PreventiveCare;
import com.rtms.entity.PreventiveCare.Status;
import com.rtms.entity.PreventiveCare.Type;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.PreventiveCareRepository;
import com.rtms.repository.UserRepository;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class PreventiveCareService {
    private static final String TIME_ZONE = "Asia/Ho_Chi_Minh";
    private final CareTaskSettings settings;

    private final PreventiveCareRepository care;
    private final HorseRepository horses;
    private final UserRepository users;
    private final NotificationService notifications;

    public record DatesRequest(@NotNull @FutureOrPresent LocalDate dueDate,
                               @Positive @Max(3650) Integer repeatEveryDays, @Size(max = 500) String note) {}
    public record CreateRequest(@NotNull @Positive Long horseId, @NotNull Type type,
                                @NotNull @jakarta.validation.Valid DatesRequest schedule) {}
    public record View(Long id, Long horseId, String horseName, Type type, Status status, LocalDate dueDate,
                       Integer repeatEveryDays, String note, LocalDateTime completedAt, Long completedBy,
                       Long nextScheduleId, boolean standardInterval, boolean overdue, LocalDate restUntil, LocalDate monitorUntil) {}

    // Chỉ gọi khi hồ sơ chuyển sang ADMITTED, sau khi đã phân công bác sĩ.
    void scheduleFromAdmission(MedicalRecord record) {
        schedule(record.getHorse(), Type.VACCINATION, record.getLastVaccinationDate());
        schedule(record.getHorse(), Type.DEWORMING, record.getLastDewormingDate());
        schedule(record.getHorse(), Type.FARRIER, record.getLastFarrierDate());
    }

    static LocalDate automaticDate(Type type, LocalDate date) {
        return type == Type.VACCINATION && date.getDayOfWeek() == DayOfWeek.SUNDAY ? date.plusDays(1) : date;
    }

    static void validateVaccinationDay(Type type, LocalDate date) {
        if (type == Type.VACCINATION && date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            throw ApiException.badRequest("Chủ nhật chỉ trực cấp cứu, không tiêm phòng.");
        }
    }

    private java.util.Optional<PreventiveCare> pending(Horse horse, Type type) {
        if (type != Type.VACCINATION && type != Type.DEWORMING) return java.util.Optional.empty();
        return care.findFirstByHorse_IdAndTypeAndStatusOrderByDueDateAscIdAsc(horse.getId(), type, Status.SCHEDULED);
    }

    private void schedule(Horse horse, Type type, LocalDate lastDate) {
        if (lastDate == null || pending(horse, type).isPresent()) return;
        care.save(PreventiveCare.builder().horse(horse).type(type).status(Status.SCHEDULED)
                .dueDate(automaticDate(type, settings.nextPreventiveDate(type, lastDate))).standardInterval(true).build());
    }

    @Transactional(readOnly = true)
    public List<View> list(Long horseId, Status status) {
        return care.calendar(horseId, status).stream().map(item -> view(item, null)).toList();
    }

    public View create(CreateRequest request) {
        // Serialize concurrent attempts to create the first pending appointment for a horse.
        Horse horse = lockHorse(request.horseId());
        requireActive(horse);
        pending(horse, request.type()).ifPresent(existing -> {
            String label = request.type() == Type.VACCINATION ? "tiêm phòng" : "tẩy giun";
            throw ApiException.conflict("PREVENTIVE_CARE_ALREADY_SCHEDULED",
                    horse.getName() + " đã có lịch " + label + " ngày " + CareAccess.date(existing.getDueDate())
                            + ". Vui lòng sửa hoặc hủy lịch hiện có.", view(existing, null));
        });
        var item = PreventiveCare.builder().horse(horse).type(request.type()).status(Status.SCHEDULED).build();
        apply(item, request.schedule());
        return view(care.save(item), null);
    }

    public View update(Long id, DatesRequest request) {
        PreventiveCare item = open(id);
        requireActive(item.getHorse());
        if (!item.getDueDate().equals(request.dueDate())) {
            item.setRemindedAt(null);
            item.setWeekRemindedAt(null);
        }
        apply(item, request);
        return view(item, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public View complete(Long id, Long vetId) {
        Long horseId = care.findHorseId(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch chăm sóc dự phòng."));
        // Keep the same lock order as manual scheduling before finding or creating the next visit.
        requireActive(lockHorse(horseId));
        PreventiveCare item = open(id);
        var completedAt = LocalDateTime.now(ZoneId.of(TIME_ZONE));
        if (item.getDueDate().isAfter(completedAt.toLocalDate())) {
            throw ApiException.conflict("Chưa đến ngày thực hiện lịch chăm sóc.");
        }
        validateVaccinationDay(item.getType(), completedAt.toLocalDate());
        item.setStatus(Status.COMPLETED);
        item.setCompletedAt(completedAt);
        if (item.getType() == Type.VACCINATION) {
            var config = settings.medical();
            var day = completedAt.toLocalDate();
            if (config.vaccinationRestDays() > 0) item.setRestUntil(day.plusDays(config.vaccinationRestDays() - 1));
            if (config.vaccinationMonitoringDays() > 0) item.setMonitorUntil(day.plusDays(config.vaccinationMonitoringDays() - 1));
        }
        item.setCompletedBy(users.getReferenceById(vetId));
        Long nextId = null;
        boolean standard = Boolean.TRUE.equals(item.getStandardInterval());
        if (standard || item.getRepeatEveryDays() != null) {
            // Older data may already include another pending appointment.
            var existing = pending(item.getHorse(), item.getType());
            if (existing.isPresent()) return view(item, existing.get().getId());
            var next = PreventiveCare.builder().horse(item.getHorse()).type(item.getType()).status(Status.SCHEDULED)
                    .standardInterval(standard)
                    .dueDate(automaticDate(item.getType(), standard ? settings.nextPreventiveDate(item.getType(), completedAt.toLocalDate())
                            : completedAt.toLocalDate().plusDays(item.getRepeatEveryDays())))
                    .repeatEveryDays(item.getRepeatEveryDays()).note(item.getNote()).build();
            nextId = care.save(next).getId();
        }
        return view(item, nextId);
    }

    public View cancel(Long id) {
        PreventiveCare item = open(id);
        item.setStatus(Status.CANCELED);
        return view(item, null);
    }

    @Scheduled(cron = "0 0 7 * * *", zone = TIME_ZONE)
    public void sendReminders() {
        sendReminders(LocalDate.now(ZoneId.of(TIME_ZONE)));
    }

    public void sendReminders(LocalDate today) {
        var config = settings.medical();
        var first = today.plusDays(config.reminderFirstDays());
        for (PreventiveCare item : care.lockDueReminders(Status.SCHEDULED, first, today.plusDays(config.reminderLastDays()))) {
            Horse horse = item.getHorse();
            if (horse.getLifeStatus() != LifeStatus.ACTIVE) continue;
            var vet = horse.getVet();
            String task = switch (item.getType()) {
                case VACCINATION -> "Tiêm phòng";
                case DEWORMING -> "Tẩy giun";
                case FARRIER -> "Kiểm tra móng";
            };
            String content = task + " cho " + horse.getName() + " có lịch ngày " + item.getDueDate() + ".";
            String link = "/vet/preventive-care/" + item.getId();
            if (vet != null && vet.isActive() && vet.getRole().getCode() == RoleCode.VETERINARIAN) {
                notifications.notify(vet, "Lịch chăm sóc dự phòng", content, link);
            } else {
                var recipients = users.findByRole_CodeAndActiveTrue(RoleCode.VETERINARIAN);
                if (recipients.isEmpty()) continue;
                recipients.forEach(recipient -> notifications.notify(recipient, "Lịch chăm sóc dự phòng", content, link));
            }
            var sentAt = LocalDateTime.now(ZoneId.of(TIME_ZONE));
            if (item.getDueDate().equals(first)) item.setWeekRemindedAt(sentAt);
            else item.setRemindedAt(sentAt);
        }
    }

    private PreventiveCare open(Long id) {
        var item = care.lockById(id).filter(c -> !c.getHorse().isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch chăm sóc dự phòng."));
        if (item.getStatus() != Status.SCHEDULED) throw ApiException.conflict("Lịch đã hoàn tất hoặc đã hủy.");
        return item;
    }

    private Horse lockHorse(Long horseId) {
        return horses.findForUpdate(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
    }

    private void requireActive(Horse horse) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) throw ApiException.conflict("Ngựa chưa hoặc không còn ở trang trại.");
    }

    private void apply(PreventiveCare item, DatesRequest request) {
        validateVaccinationDay(item.getType(), request.dueDate());
        item.setDueDate(request.dueDate());
        item.setRepeatEveryDays(request.repeatEveryDays());
        if (request.repeatEveryDays() != null) item.setStandardInterval(false);
        item.setNote(request.note());
    }

    private View view(PreventiveCare item, Long nextId) {
        var vet = item.getCompletedBy();
        return new View(item.getId(), item.getHorse().getId(), item.getHorse().getName(), item.getType(), item.getStatus(),
                item.getDueDate(), item.getRepeatEveryDays(), item.getNote(), item.getCompletedAt(),
                vet == null ? null : vet.getId(), nextId, Boolean.TRUE.equals(item.getStandardInterval()),
                item.getStatus() == Status.SCHEDULED && item.getDueDate().isBefore(LocalDate.now(ZoneId.of(TIME_ZONE))),
                item.getRestUntil(), item.getMonitorUntil());
    }
}
