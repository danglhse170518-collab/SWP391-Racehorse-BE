package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class GroomTimetableService {
    private final UserRepository users;
    private final GroomAssignmentService assignments;
    private final CareTaskRepository tasks;
    private final DailyHealthCheckRepository healthChecks;
    private final GroomLeaveRequestRepository leaves;
    private final TrainingSessionRepository sessions;
    private final DietPlanRepository diets;
    private final PrescriptionRepository prescriptions;
    private final CareTaskSettings settings;
    private final Clock clock;
    private final PreventiveCareRepository preventive;

    public record Animal(Long id, String code, String name, String stall, boolean covering) {}
    public record Work(String type, String label, Long sourceId, Animal horse, LocalTime time,
                       LocalTime end, String status) {}
    public record Day(LocalDate date, boolean onLeave, List<Animal> horses, List<Work> tasks) {}
    public record Week(Long groomId, String groomName, LocalDate monday, List<Day> days) {}

    private static Animal animal(Horse horse, Long id) {
        var primary = GroomAssignmentService.primaryOf(horse);
        return new Animal(horse.getId(), horse.getCode(), horse.getName(),
                horse.getStall() == null ? null : horse.getStall().getCode(),
                primary != null && !primary.getId().equals(id));
    }

    @Transactional(readOnly = true)
    public Week week(LocalDate date, Long requested, AuthUser actor) {
        Long id = actor.role() == RoleCode.GROOM ? actor.id() : requested;
        if (actor.role() != RoleCode.CLUB_MANAGER &&
                (actor.role() != RoleCode.GROOM || requested != null && !requested.equals(id))) {
            throw ApiException.forbidden("Chỉ được xem lịch của mình.");
        }
        if (id == null) throw ApiException.badRequest("Chọn nhân viên chăm sóc.");
        var groom = users.findById(id).filter(u -> u.getRole().getCode() == RoleCode.GROOM)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy Groom."));
        var start = date.with(DayOfWeek.MONDAY);
        var end = start.plusDays(6);
        var today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")));
        var leave = leaves.findOverlapping(id, List.of(GroomLeaveStatus.APPROVED), start, end);
        var existing = tasks.findByTaskDateBetween(start, end);
        var training = sessions.findByGroom_IdAndSessionDateBetween(id, start, end);
        var plans = new HashMap<Long, List<DietPlan>>();
        var monitoring = preventive.monitoring(start, end.plusDays(1).atStartOfDay());
        var roster = new LinkedHashMap<LocalDate, List<Animal>>();
        var daysOff = new HashSet<LocalDate>();
        for (LocalDate day : start.datesUntil(end.plusDays(1)).toList()) {
            boolean off = leave.stream().anyMatch(l -> !l.getStartDate().isAfter(day)
                    && (l.getEndDate() == null || !day.isAfter(l.getEndDate())));
            var animals = off ? List.<Animal>of() : assignments.horsesCaredBy(id, day).stream()
                    .filter(h -> h.getAdmittedAt() == null || !day.isBefore(h.getAdmittedAt()))
                    .map(h -> animal(h, id)).toList();
            roster.put(day, animals);
            if (off) daysOff.add(day);
        }
        var ids = roster.values().stream().flatMap(Collection::stream).map(Animal::id).distinct().toList();
        record CheckKey(Long horseId, LocalDate day) {}
        var completed = new HashMap<CheckKey, Long>();
        if (!ids.isEmpty()) {
            for (var check : healthChecks.findByHorse_IdInAndCheckDateBetween(ids, start, end)) {
                completed.put(new CheckKey(check.getHorse().getId(), check.getCheckDate()), check.getId());
            }
        }
        var days = new ArrayList<Day>();
        for (var entry : roster.entrySet()) {
            var day = entry.getKey();
            var animals = entry.getValue();
            boolean off = daysOff.contains(day);
            var work = new ArrayList<Work>();
            var actual = existing.stream().filter(t -> day.equals(t.getTaskDate())).toList();
            for (var t : actual) {
                if (t.getGroom() == null || !id.equals(t.getGroom().getId())) continue;
                work.add(new Work(t.getTaskType().name(), t.getTaskType().getDisplayName(), t.getId(),
                        animal(t.getHorse(), id), t.getDueTime(), null, t.getStatus().name()));
            }
            for (var s : training) {
                if (day.equals(s.getSessionDate()) && s.getStatus() != SessionStatus.CANCELED) {
                    work.add(new Work("TRAINING", "Hỗ trợ huấn luyện", s.getId(), animal(s.getPlan().getHorse(), id),
                            s.getStartTime(), s.getEndTime(), s.getStatus().name()));
                }
            }
            // Preview only. Generation and stock changes remain in the daily care workflow.
            if (day.isAfter(today) && !animals.isEmpty()) {
                var doses = prescriptions.findActiveOn(day);
                for (var h : animals) {
                    var saved = actual.stream().filter(t -> h.id.equals(t.getHorse().getId())).toList();
                    if (saved.stream().noneMatch(t -> t.getTaskType() == CareTaskType.CLEANING)) {
                        work.add(new Work("CLEANING", "Dọn chuồng", null, h, settings.cleaningTime(), null, "PROJECTED"));
                    }
                    plans.computeIfAbsent(h.id, key -> diets.findByHorse_IdAndStatusIn(key,
                            List.of(DietPlanStatus.ACTIVE, DietPlanStatus.APPROVED))).stream()
                            .filter(p -> p.getValidFrom() != null && !p.getValidFrom().isAfter(day))
                            .max(Comparator.comparing(DietPlan::getValidFrom).thenComparing(DietPlan::getId))
                            .ifPresent(p -> p.getItems().stream().map(DietItem::getMeal).distinct()
                                    .filter(m -> saved.stream().noneMatch(t -> t.getTaskType() == CareTaskType.FEEDING && t.getMeal() == m))
                                    .forEach(m -> work.add(new Work("FEEDING", "Cho ăn", null, h, settings.mealTime(m), null, "PROJECTED"))));
                    for (var p : doses) {
                        if (!h.id.equals(p.getRecord().getHorse().getId())) continue;
                        for (var time : CareTaskService.doseTimes(p.getDosesPerDay())) {
                            if (saved.stream().noneMatch(t -> p.getId().equals(t.getPrescriptionId()) && time.equals(t.getDueTime()))) {
                                work.add(new Work("MEDICATION", "Cho thuốc", null, h, time, null, "PROJECTED"));
                            }
                        }
                    }
                }
            }
            for (var horse : animals) {
                boolean afterShot = monitoring.stream().anyMatch(p -> p.getHorse().getId().equals(horse.id())
                        && !day.isBefore(p.getCompletedAt().toLocalDate()) && !day.isAfter(p.getMonitorUntil()));
                Long checkId = completed.get(new CheckKey(horse.id(), day));
                String status = checkId != null ? "DONE" : day.isBefore(today) ? "MISSED"
                        : day.equals(today) ? "PENDING" : "PROJECTED";
                work.add(new Work("OBSERVATION", afterShot ? "Ghi sức khỏe và theo dõi sau tiêm" : "Ghi sức khỏe hằng ngày",
                        checkId, horse, LocalTime.of(7, 0), null, status));
            }
            work.sort(Comparator.comparing(Work::time, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(w -> w.horse.id));
            days.add(new Day(day, off, animals, work));
        }
        return new Week(id, groom.getFullName(), start, days);
    }
}
