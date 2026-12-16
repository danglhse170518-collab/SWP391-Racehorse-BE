package com.rtms.service;

import com.rtms.dto.response.PreventiveCareBoard;
import com.rtms.dto.response.PreventiveCareBoard.Area;
import com.rtms.dto.response.PreventiveCareBoard.HorseRow;
import com.rtms.entity.Horse;
import com.rtms.entity.PreventiveCare;
import com.rtms.entity.PreventiveCare.Status;
import com.rtms.entity.PreventiveCare.Type;
import com.rtms.entity.PreventiveCareTemplate;
import com.rtms.entity.PreventiveCareTemplate.Vaccine;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.PreventiveCareRepository;
import com.rtms.repository.PreventiveCareRepository.PendingSummary;
import com.rtms.repository.PreventiveCareTemplateRepository;
import com.rtms.repository.UserRepository;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class PreventiveCareService {
    private static final String TIME_ZONE = "Asia/Ho_Chi_Minh";
    static final ZoneId ZONE = ZoneId.of(TIME_ZONE);
    private final CareTaskSettings settings;
    private final PreventiveCareTemplateRepository templates;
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
                       Long nextScheduleId, boolean standardInterval, boolean overdue, Long daysRemaining,
                       Long templateId, Vaccine vaccine, String vaccineName, Integer doseNumber,
                       Integer primaryDoses, boolean booster, Integer nextIntervalDays,
                       LocalDate nominalDueDate, boolean dailyHoof) {}

    // Chỉ gọi trong giao dịch chuyển hồ sơ sang ADMITTED, sau khi đã phân công bác sĩ.
    boolean scheduleFromAdmission(Horse horse) {
        LocalDate admitted = horse.getAdmittedAt();
        scheduleHoofCheck(horse, admitted);
        var template = templates.findFirstByOrderByIdDesc().orElse(null);
        if (template == null) return false;
        schedule(horse, template, null, null, admitted.plusDays(template.getDewormingEveryDays()));
        template.getVaccines().forEach((vaccine, rule) ->
                schedule(horse, template, vaccine, 1, admitted.plusDays(rule.getFirstAfterDays())));
        return true;
    }

    private PreventiveCare schedule(Horse horse, PreventiveCareTemplate template, Vaccine vaccine,
                                    Integer doseNumber, LocalDate nominalDate) {
        var type = vaccine == null ? Type.DEWORMING : Type.VACCINATION;
        return care.save(PreventiveCare.builder().horse(horse).type(type).status(Status.SCHEDULED)
                .template(template).vaccine(vaccine).doseNumber(doseNumber).standardInterval(true)
                .nominalDueDate(nominalDate).dueDate(adjustSunday(nominalDate)).build());
    }

    private static LocalDate adjustSunday(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SUNDAY ? date.minusDays(1) : date;
    }

    private void scheduleHoofCheck(Horse horse, LocalDate day) {
        care.save(PreventiveCare.builder().horse(horse).type(Type.FARRIER).status(Status.SCHEDULED)
                .standardInterval(true).hoofCheckDay(day).dueDate(day).build());
    }

    @Scheduled(cron = "0 0 0 * * *", zone = TIME_ZONE)
    @EventListener(ApplicationReadyEvent.class)
    public void refreshHoofChecks() {
        ensureHoofChecks(LocalDate.now(ZONE));
    }

    void ensureHoofChecks(LocalDate day) {
        horses.findMissingDailyHoofChecks(day).forEach(horse -> scheduleHoofCheck(horse, day));
    }

    @Transactional(readOnly = true)
    public PreventiveCareBoard monitoring() {
        LocalDate today = LocalDate.now(ZONE);
        var residents = horses.findHorsesInActiveStalls().stream().collect(Collectors.groupingBy(
                h -> h.getStall().getArea().getId(), LinkedHashMap::new, Collectors.toList()));
        var pending = care.summarizeByHorse(Status.SCHEDULED, today).stream()
                .collect(Collectors.toMap(PendingSummary::getHorseId, Function.identity()));
        var areas = residents.entrySet().stream().map(entry -> {
            var group = entry.getValue();
            var rows = group.stream().map(horse -> {
                var stall = horse.getStall();
                var summary = pending.get(horse.getId());
                LocalDate next = summary == null ? null : summary.getNextDueDate();
                LocalDate admitted = horse.getAdmittedAt();
                return new HorseRow(horse.getId(), horse.getCode(), horse.getName(), stall.getId(), stall.getCode(),
                        horse.getHealthStatus(), admitted, admitted == null ? null : ChronoUnit.DAYS.between(admitted, today),
                        summary == null ? 0 : summary.getScheduledCount(), summary == null ? 0 : summary.getOverdueCount(),
                        next, next == null ? null : ChronoUnit.DAYS.between(today, next));
            }).toList();
            return new Area(entry.getKey(), group.getFirst().getStall().getArea().getName(), rows.size(), rows);
        }).toList();
        return new PreventiveCareBoard(today, areas);
    }

    @Transactional(readOnly = true)
    public List<View> list(Long horseId, Status status) {
        return care.calendar(horseId, status).stream().map(item -> view(item, null)).toList();
    }

    public View create(CreateRequest request) {
        Horse horse = horses.findById(request.horseId()).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        requireActive(horse);
        var item = PreventiveCare.builder().horse(horse).type(request.type()).status(Status.SCHEDULED).build();
        apply(item, request.schedule());
        return view(care.save(item), null);
    }

    public View update(Long id, DatesRequest request) {
        PreventiveCare item = open(id);
        requireActive(item.getHorse());
        LocalDate previousDate = item.getDueDate();
        if (item.getTemplate() != null || item.getHoofCheckDay() != null) {
            if (request.repeatEveryDays() != null) {
                throw ApiException.badRequest("Không thể thay chu kỳ riêng cho lịch tự động.");
            }
            if (!previousDate.equals(request.dueDate())) {
                if (item.getHoofCheckDay() != null) {
                    throw ApiException.badRequest("Không thể đổi ngày kiểm tra móng hằng ngày.");
                }
                var adjusted = adjustSunday(request.dueDate());
                if (adjusted.isBefore(LocalDate.now(ZONE))) {
                    throw ApiException.badRequest("Sau khi lùi về thứ Bảy, ngày hẹn đã qua.");
                }
                item.setNominalDueDate(request.dueDate());
                item.setDueDate(adjusted);
            }
            item.setNote(request.note());
        } else {
            apply(item, request);
        }
        if (!previousDate.equals(item.getDueDate())) {
            item.setRemindedAt(null);
            item.setWeekRemindedAt(null);
        }
        return view(item, null);
    }

    public View complete(Long id, Long vetId) {
        PreventiveCare item = open(id);
        requireActive(item.getHorse());
        var completedAt = LocalDateTime.now(ZONE);
        item.setStatus(Status.COMPLETED);
        item.setCompletedAt(completedAt);
        item.setCompletedBy(users.getReferenceById(vetId));
        Long nextId = null;
        boolean standard = Boolean.TRUE.equals(item.getStandardInterval());
        if (item.getHoofCheckDay() != null) {
            // Công việc của ngày tiếp theo được tạo lúc 00:00, kể cả khi hôm nay chưa hoàn tất.
            return view(item, null);
        }
        if (item.getTemplate() != null) {
            var template = item.getTemplate();
            var vaccine = item.getVaccine();
            Integer dose = vaccine == null ? null : item.getDoseNumber() + 1;
            var nominal = completedAt.toLocalDate().plusDays(item.nextIntervalDays());
            nextId = schedule(item.getHorse(), template, vaccine, dose, nominal).getId();
        } else if (standard || item.getRepeatEveryDays() != null) {
            var next = PreventiveCare.builder().horse(item.getHorse()).type(item.getType()).status(Status.SCHEDULED)
                    .standardInterval(standard)
                    .dueDate(standard ? settings.nextPreventiveDate(item.getType(), completedAt.toLocalDate())
                            : completedAt.toLocalDate().plusDays(item.getRepeatEveryDays()))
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
        sendReminders(LocalDate.now(ZONE));
    }

    public void sendReminders(LocalDate today) {
        for (PreventiveCare item : care.lockDueReminders(Status.SCHEDULED, today.plusDays(7), today.plusDays(1))) {
            Horse horse = item.getHorse();
            if (horse.getLifeStatus() != LifeStatus.ACTIVE) continue;
            var vet = horse.getVet();
            String task = switch (item.getType()) {
                case VACCINATION -> item.getVaccine() == null ? "Tiêm phòng"
                        : "Tiêm phòng " + item.getVaccine().getLabel() + " (mũi " + item.getDoseNumber() + ")";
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
            var sentAt = LocalDateTime.now(ZONE);
            if (item.getDueDate().equals(today.plusDays(7))) item.setWeekRemindedAt(sentAt);
            else item.setRemindedAt(sentAt);
        }
    }

    private PreventiveCare open(Long id) {
        var item = care.lockById(id).filter(c -> !c.getHorse().isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy lịch chăm sóc dự phòng."));
        if (item.getStatus() != Status.SCHEDULED) throw ApiException.conflict("Lịch đã hoàn tất hoặc đã hủy.");
        return item;
    }

    private void requireActive(Horse horse) {
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) throw ApiException.conflict("Ngựa chưa hoặc không còn ở trang trại.");
    }

    private void apply(PreventiveCare item, DatesRequest request) {
        item.setDueDate(request.dueDate());
        item.setRepeatEveryDays(request.repeatEveryDays());
        if (request.repeatEveryDays() != null) item.setStandardInterval(false);
        item.setNote(request.note());
    }

    private View view(PreventiveCare item, Long nextId) {
        var vet = item.getCompletedBy();
        var template = item.getTemplate();
        var vaccine = item.getVaccine();
        Integer primary = vaccine == null ? null : template.getVaccines().get(vaccine).getPrimaryDoses();
        Long remaining = item.getStatus() == Status.SCHEDULED
                ? ChronoUnit.DAYS.between(LocalDate.now(ZONE), item.getDueDate()) : null;
        return new View(item.getId(), item.getHorse().getId(), item.getHorse().getName(), item.getType(), item.getStatus(),
                item.getDueDate(), item.getRepeatEveryDays(), item.getNote(), item.getCompletedAt(),
                vet == null ? null : vet.getId(), nextId, Boolean.TRUE.equals(item.getStandardInterval()),
                remaining != null && remaining < 0, remaining, template == null ? null : template.getId(),
                vaccine, vaccine == null ? null : vaccine.getLabel(), item.getDoseNumber(), primary,
                primary != null && item.getDoseNumber() > primary, item.nextIntervalDays(),
                item.getNominalDueDate(), item.getHoofCheckDay() != null);
    }
}
