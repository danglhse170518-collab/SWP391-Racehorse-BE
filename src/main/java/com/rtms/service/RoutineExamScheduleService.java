package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.dto.response.RoutineExamScheduleResponse;
import com.rtms.dto.response.RoutineExamScheduleResponse.Entry;
import com.rtms.dto.response.RoutineExamScheduleResponse.Status;
import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RoutineExamScheduleService {
    private static final ZoneId FARM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String REMINDER_PREFIX = "/horse-workflow.html?routineDate=";
    private final HorseRepository horses;
    private final MedicalRecordRepository exams;
    private final StableAreaRepository areas;
    private final NotificationRepository notifications;
    private final NotificationService notificationService;
    private final UserRepository users;

    @Transactional(readOnly = true)
    public RoutineExamScheduleResponse currentWeek() {
        LocalDate today = LocalDate.now(FARM_ZONE);
        return new RoutineExamScheduleResponse(today, entries(today));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> reminders(AuthUser vet) {
        return notifications.findByUser_IdAndLinkStartingWithOrderByIdDesc(vet.id(), REMINDER_PREFIX,
                PageRequest.of(0, 20)).map(NotificationResponse::from).getContent();
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sendDueReminders() {
        sendDueReminders(LocalDate.now(FARM_ZONE));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sendDueReminders(LocalDate today) {
        // Serialize reminder generation across instances before checking existing notification links.
        areas.lockHorseAreas();
        record AreaCheck(Integer id, String name, LocalDate date) {}
        var outstanding = new LinkedHashSet<AreaCheck>();
        for (Entry entry : entries(today)) {
            if (entry.status() == Status.DUE || entry.status() == Status.OVERDUE) {
                outstanding.add(new AreaCheck(entry.areaId(), entry.areaName(), entry.scheduledFor()));
            }
        }
        if (outstanding.isEmpty()) return;
        var vets = users.findByRole_CodeAndActiveTrue(RoleCode.VETERINARIAN);
        for (AreaCheck check : outstanding) {
            String link = REMINDER_PREFIX + check.date() + "&areaId=" + check.id();
            for (var vet : vets) {
                if (!notifications.existsByUser_IdAndLink(vet.getId(), link)) {
                    notificationService.notify(vet, "Lịch khám định kỳ", "Khu " + check.name()
                            + " có ngựa chờ khám theo lịch " + check.date() + ".", link);
                }
            }
        }
    }

    Stall requireDueSlot(Horse horse, LocalDate date, Integer stallId) {
        Stall stall = horse.getStall();
        LocalDate today = LocalDate.now(FARM_ZONE);
        if (date == null || stallId == null) {
            throw ApiException.badRequest("Vui lòng cung cấp cả ngày khám và ô chuồng.");
        }
        if (stall == null || !stall.getId().equals(stallId) || !stall.isActive() || stall.getArea().isMedicineStore()
                || !date.equals(dateForArea(stall.getArea().getId(), monday(today)))
                || date.isAfter(today) || arrivedAfter(horse, date)) {
            throw ApiException.conflict("Ngựa không còn trong lịch khám này. Vui lòng tải lại danh sách.");
        }
        if (exams.existsByHorse_IdAndRoutineScheduledFor(horse.getId(), date)) {
            throw ApiException.conflict("Đã lưu phiếu khám của ngựa cho lịch này.");
        }
        return stall;
    }

    private List<Entry> entries(LocalDate today) {
        LocalDate monday = monday(today);
        record ExamKey(Long horseId, LocalDate date) {}
        var completed = new HashMap<ExamKey, Long>();
        for (var result : exams.findScheduledResults(List.of(monday, monday.plusDays(3)))) {
            completed.put(new ExamKey(result.getHorseId(), result.getScheduledFor()), result.getExamId());
        }
        return horses.findHorsesInActiveStalls().stream()
                .filter(horse -> !arrivedAfter(horse, dateForArea(horse.getStall().getArea().getId(), monday)))
                .map(horse -> {
            Stall stall = horse.getStall();
            var area = stall.getArea();
            LocalDate date = dateForArea(area.getId(), monday);
            Long examId = completed.get(new ExamKey(horse.getId(), date));
            Status status = examId != null ? Status.COMPLETED
                    : date.isAfter(today) ? Status.UPCOMING : date.isBefore(today) ? Status.OVERDUE : Status.DUE;
            return new Entry(area.getId(), area.getName(), stall.getId(), stall.getCode(), horse.getId(),
                    horse.getCode(), horse.getName(), horse.getHealthStatus(), horse.getWeightKg(), date, status, examId);
        }).sorted(Comparator.comparing(Entry::scheduledFor)).toList();
    }

    private static boolean arrivedAfter(Horse horse, LocalDate date) {
        return horse.getAdmittedAt() != null && horse.getAdmittedAt().isAfter(date);
    }

    private static LocalDate monday(LocalDate today) {
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LocalDate dateForArea(int areaId, LocalDate monday) {
        return areaId % 2 == 1 ? monday : monday.plusDays(3);
    }
}
