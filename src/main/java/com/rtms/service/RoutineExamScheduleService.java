package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.dto.response.RoutineExamPlanningResponse.Round;
import com.rtms.dto.response.RoutineExamScheduleResponse;
import com.rtms.dto.response.RoutineExamScheduleResponse.Entry;
import com.rtms.dto.response.RoutineExamScheduleResponse.Status;
import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.exception.ApiException;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.rtms.service.RoutineExamPlanningService.*;

@Service
@RequiredArgsConstructor
public class RoutineExamScheduleService {
    private final HorseRepository horses;
    private final MedicalRecordRepository exams;
    private final RoutineExamPlanningService planning;
    private final VetShiftService calendar;
    private final NotificationRepository notifications;
    private final NotificationService notificationService;
    private final UserRepository users;
    private final PackageSettings packageSettings;

    @Transactional(readOnly = true)
    public RoutineExamScheduleResponse currentWeek(AuthUser vet) {
        LocalDate today = today();
        return new RoutineExamScheduleResponse(today, entries(today, assignedRounds(today, vet.id())));
    }

    // Chủ nhật cần mở được thông báo của thứ Hai tuần sau.
    private List<Round> assignedRounds(LocalDate today, Long vetId) {
        LocalDate end = monday(today).plusDays(today.getDayOfWeek() == DayOfWeek.SUNDAY ? 7 : 6);
        return planning.calendarBetween(monday(today), end).stream().filter(r -> r.assignedTo(vetId)).toList();
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> reminders(AuthUser vet) {
        var links = assignedRounds(today(), vet.id()).stream().map(r ->
                reminderLink(r.areaId(), r.scheduledFor(), r.shiftType())).collect(Collectors.toSet());
        if (links.isEmpty()) return List.of();
        return notifications.findByUser_IdAndLinkInOrderByIdDesc(vet.id(), links).stream()
                .map(NotificationResponse::from).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sendDueReminders(LocalDate today) {
        calendar.lockCalendar();
        LocalDate tomorrow = today.plusDays(1);
        var rounds = planning.calendarBetween(tomorrow, tomorrow);
        if (rounds.isEmpty()) return;
        var occupied = horses.findHorsesInActiveStalls().stream().filter(h -> !arrivedAfter(h, tomorrow))
                .map(h -> h.getStall().getArea().getId()).collect(Collectors.toSet());
        for (var round : rounds) {
            if (!occupied.contains(round.areaId())) continue;
            if (round.onDuty().isEmpty()) {
                planning.reportMissingDuty(round);
                continue;
            }
            String link = reminderLink(round.areaId(), tomorrow, round.shiftType());
            String times = round.shiftType().start() + "–" + round.shiftType().end();
            for (var vet : round.onDuty()) {
                if (notifications.existsByUser_IdAndLink(vet.id(), link)) continue;
                notificationService.notify(users.getReferenceById(vet.id()), "Lịch khám định kỳ",
                        "Lịch khám " + round.areaName() + " ngày " + CareAccess.date(tomorrow) + " từ " + times + ".", link);
            }
        }
    }

    Stall requireDueSlot(Horse horse, LocalDate date, Integer stallId, Long vetId) {
        Stall stall = horse.getStall();
        LocalDate today = today();
        if (date == null || stallId == null) {
            throw ApiException.badRequest("Vui lòng cung cấp cả ngày khám và ô chuồng.");
        }
        if (stall == null || !stall.getId().equals(stallId) || !stall.isActive() || stall.getArea().isMedicineStore()
                || date.isBefore(monday(today)) || date.isAfter(today) || arrivedAfter(horse, date)) {
            throw ApiException.conflict("Ngựa không còn trong lịch khám này. Vui lòng tải lại danh sách.");
        }
        planning.requireAssignment(stall.getArea().getId(), date, vetId);
        if (basicNotDue(horse, date)) {
            throw ApiException.conflict("Ngựa gói cơ bản khám định kỳ tối đa 1 lần mỗi "
                    + packageSettings.basicRoutineExamGapDays() + " ngày; chưa đến lượt khám.");
        }
        if (exams.existsByHorse_IdAndRoutineScheduledFor(horse.getId(), date)) {
            throw ApiException.conflict("Đã lưu phiếu khám của ngựa cho lịch này.");
        }
        return stall;
    }

    private List<Entry> entries(LocalDate today, List<Round> rounds) {
        if (rounds.isEmpty()) return List.of();
        record ExamKey(Long horseId, LocalDate date) {}
        var completed = new HashMap<ExamKey, Long>();
        for (var result : exams.findScheduledResults(rounds.stream().map(Round::scheduledFor).distinct().toList())) {
            completed.put(new ExamKey(result.getHorseId(), result.getScheduledFor()), result.getExamId());
        }
        var byArea = horses.findHorsesInActiveStalls().stream()
                .collect(Collectors.groupingBy(h -> h.getStall().getArea().getId()));
        List<Entry> items = new ArrayList<>();
        for (var round : rounds) {
            LocalDate date = round.scheduledFor();
            for (var horse : byArea.getOrDefault(round.areaId(), List.of())) {
                if (arrivedAfter(horse, date)) continue;
                Long examId = completed.get(new ExamKey(horse.getId(), date));
                if (examId == null && basicNotDue(horse, date)) continue;
                Stall stall = horse.getStall();
                Status status = examId != null ? Status.COMPLETED
                        : date.isAfter(today) ? Status.UPCOMING : date.isBefore(today) ? Status.OVERDUE : Status.DUE;
                items.add(new Entry(round.areaId(), round.areaName(), stall.getId(), stall.getCode(), horse.getId(),
                        horse.getCode(), horse.getName(), horse.getHealthStatus(), horse.getWeightKg(), date, status,
                        examId, round.shiftType(), round.onDuty()));
            }
        }
        return items;
    }

    /** Gói cơ bản: đã khám định kỳ trong N ngày trước ngày này thì bỏ qua đợt này (gói nâng cao khám mọi đợt). */
    boolean basicNotDue(Horse horse, LocalDate date) {
        if (horse.effectivePackage() != com.rtms.entity.enums.ServicePackage.BASIC) return false;
        var last = exams.lastRoutineBefore(horse.getId(), date.atStartOfDay());
        return last != null && last.toLocalDate().plusDays(packageSettings.basicRoutineExamGapDays()).isAfter(date);
    }

    private static boolean arrivedAfter(Horse horse, LocalDate date) {
        return horse.getAdmittedAt() != null && horse.getAdmittedAt().isAfter(date);
    }
}
