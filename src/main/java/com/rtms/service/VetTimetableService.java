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
public class VetTimetableService {
    private final UserRepository users;
    private final InjuryCheckService injuryChecks;
    private final HorseRepository horses;
    private final TrainingLockRepository trainingLocks;
    private final VetShiftRepository shifts;
    private final HorseAdmissionRepository admissions;
    private final IncidentRepository incidents;
    private final TreatmentMonitoringService monitoring;
    private final Clock clock;
    private final PreventiveCareRepository preventive;
    private final RoutineExamPlanningService rounds;
    private final ClubHolidayRepository holidays;

    public record Patient(Long id, String code, String name) {
        static Patient of(Horse h) { return new Patient(h.getId(), h.getCode(), h.getName()); }
    }
    public record Task(String type, Long sourceId, String label, Patient horse, String status) {}
    public record Slot(LocalDate date, ShiftType shift, LocalTime start, LocalTime end,
                       boolean onDuty, boolean emergencyOnly, List<Task> tasks) {}
    public record Week(Long vetId, String vetName, LocalDate monday, List<Patient> patients,
                       List<Slot> slots, List<Task> needsRescheduling, List<InjuryCheckService.Daily> dailyChecks,
                       List<Task> attention) {}

    @Transactional(readOnly = true)
    public Week week(LocalDate date, Long requestedId, AuthUser actor) {
        Long id = actor.role() == RoleCode.VETERINARIAN ? actor.id() : requestedId;
        if (id == null) throw ApiException.badRequest("Chọn bác sĩ để xem lịch.");
        if (actor.role() != RoleCode.CLUB_MANAGER &&
                (actor.role() != RoleCode.VETERINARIAN || requestedId != null && !id.equals(requestedId))) {
            throw ApiException.forbidden("Chỉ được xem lịch của mình.");
        }
        var vet = users.findById(id).filter(u -> u.getRole().getCode() == RoleCode.VETERINARIAN)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy bác sĩ."));
        var start = date.with(DayOfWeek.MONDAY);
        var end = start.plusDays(6);
        var assigned = horses.findByVet_IdAndLifeStatusInOrderByName(id, List.of(LifeStatus.ACTIVE))
                .stream().filter(h -> !h.isDeleted()).toList();
        var monitored = assigned.stream().filter(h -> HorseTreatmentService.needsFollowUp(h)
                || h.isTrainingLocked() || trainingLocks.existsByHorse_IdAndLiftedAtIsNull(h.getId())).toList();
        var plans = new HashMap<Long, TreatmentMonitoringService.View>();
        var attention = new ArrayList<Task>();
        var today = LocalDate.now(clock);
        for (var horse : monitored) {
            var exam = monitoring.latest(horse.getId());
            var plan = monitoring.describe(horse, exam, monitoring.plan(exam));
            plans.put(horse.getId(), plan);
            String label = switch (plan.status()) {
                case "WAITING_UNLOCK" -> "Chờ mở khóa tập luyện";
                case "OVERDUE" -> "Quá hạn tái khám " + CareAccess.date(plan.followUpDate());
                case "REVIEW_REQUIRED" -> "Hết thời gian theo dõi, chờ đánh giá";
                default -> null;
            };
            if (label != null) attention.add(new Task(plan.status(), plan.recordId(), label, Patient.of(horse), plan.status()));
        }
        var dailyHorses = monitored.stream().filter(h -> {
            var p = plans.get(h.getId());
            // Quan sát hằng ngày thuộc lịch Groom. Bác sĩ chỉ có lịch chuyên môn theo chu kỳ và tái khám.
            return p.mode() == TreatmentMonitoringPlan.Mode.INTERVAL;
        }).toList();
        var closed = new HashSet<LocalDate>();
        holidays.findAllById(start.datesUntil(end.plusDays(1)).toList()).forEach(h -> closed.add(h.getDate()));
        var duty = shifts.calendar(start, end, id);
        var slots = new ArrayList<Slot>();
        var careSlots = new ArrayList<Slot>();
        var dailyChecks = dailyHorses.stream().flatMap(h -> injuryChecks.week(h, start).days().stream())
                .sorted(Comparator.comparing(InjuryCheckService.Daily::date)).toList();
        var patients = dailyHorses.stream().filter(h -> dailyChecks.stream().anyMatch(c -> c.horseId().equals(h.getId())))
                .map(Patient::of).toList();
        var pending = new ArrayList<Task>();
        for (LocalDate day : start.datesUntil(end.plusDays(1)).toList()) {
            boolean sunday = day.getDayOfWeek() == DayOfWeek.SUNDAY;
            boolean morningDuty = duty.stream().anyMatch(s -> day.equals(s.getShiftDate())
                    && s.getShiftType() == ShiftType.MORNING);
            for (var type : ShiftType.values()) {
                boolean working = duty.stream().anyMatch(s -> day.equals(s.getShiftDate()) && type == s.getShiftType());
                var slot = new Slot(day, type, type.start(), type.end(), working, working && sunday, new ArrayList<>());
                slots.add(slot);
                if (working) {
                    slot.tasks.add(new Task("ALERT_DUTY", null, "Trực cảnh báo Groom và cấp cứu", null, null));
                    if (!sunday) slot.tasks.add(new Task("ADMISSION_DUTY", null, "Trực khám nhập chuồng", null, null));
                } else if (!sunday && !closed.contains(day) && vet.isActive()
                        && type == (morningDuty ? ShiftType.AFTERNOON : ShiftType.MORNING)) {
                    careSlots.add(slot);
                }
            }
        }
        for (var shot : preventive.monitoring(start, end.plusDays(1).atStartOfDay())) {
            if (assigned.stream().noneMatch(h -> h.getId().equals(shot.getHorse().getId()))) continue;
            for (var slot : careSlots) {
                if (slot.date.isBefore(shot.getCompletedAt().toLocalDate()) || slot.date.isAfter(shot.getMonitorUntil())) continue;
                slot.tasks.add(new Task("POST_VACCINATION", shot.getId(), "Theo dõi sau tiêm",
                        Patient.of(shot.getHorse()), "PROJECTED"));
            }
        }
        for (var check : dailyChecks) {
            var p = plans.get(check.horseId());
            var patient = patients.stream().filter(h -> h.id().equals(check.horseId())).findFirst().orElseThrow();
            var task = new Task("PRIMARY_CARE", check.checkId(), "Cần theo dõi", patient, check.status());
            slots.stream().filter(s -> s.date.equals(check.date()) && !s.emergencyOnly && !closed.contains(s.date)
                    && s.date.getDayOfWeek() != DayOfWeek.SUNDAY && vet.isActive()
                    && (p.shiftType() == null ? careSlots.contains(s) : p.shiftType() == s.shift))
                    .findFirst().ifPresentOrElse(s -> s.tasks.add(task), () -> {
                        if (p.shiftType() != null) pending.add(task);
                    });
        }
        for (Horse horse : monitored) {
            var plan = plans.get(horse.getId());
            var dateDue = plan.followUpDate();
            if (dateDue == null || dateDue.isBefore(start) || dateDue.isAfter(end)) continue;
            var task = new Task("FOLLOW_UP", plan.recordId(), "Tái khám " + CareAccess.date(dateDue),
                    Patient.of(horse), dateDue.isBefore(today) ? "OVERDUE" : "PENDING");
            slots.stream().filter(s -> s.date.equals(dateDue) && vet.isActive() && !closed.contains(dateDue)
                    && dateDue.getDayOfWeek() != DayOfWeek.SUNDAY
                    && (plan.shiftType() == null ? careSlots.contains(s) : plan.shiftType() == s.shift))
                    .findFirst().ifPresentOrElse(s -> s.tasks.add(task), () -> pending.add(task));
        }
        for (var a : admissions.unfinishedForVet(id)) {
            if (a.getArrivalDate() == null || a.getArrivalDate().isBefore(start) || a.getArrivalDate().isAfter(end)) continue;
            var task = new Task("ADMISSION", a.getId(), "Khám nhập chuồng", Patient.of(a.getHorse()), a.getStatus().name());
            slots.stream().filter(s -> s.onDuty && !s.emergencyOnly && s.date.equals(a.getArrivalDate())
                    && s.shift == a.getShiftType()).findFirst().ifPresentOrElse(s -> s.tasks.add(task), () -> pending.add(task));
        }
        for (var r : rounds.calendarBetween(start, end)) {
            if (r.assignedTo(id)) slots.stream().filter(s -> s.date.equals(r.scheduledFor()) && s.shift == r.shiftType())
                    .findFirst().ifPresent(s -> s.tasks.add(new Task("ROUND", r.id(), "Khám định kỳ " + r.areaName(), null, null)));
        }
        for (var c : preventive.findByHorse_Vet_IdAndDueDateBetweenOrderByDueDateAscIdAsc(id, start, end)) {
            if (c.getHorse().isDeleted() || c.getHorse().getLifeStatus() != LifeStatus.ACTIVE
                    || c.getStatus() != PreventiveCare.Status.SCHEDULED) continue;
            String label = switch (c.getType()) {
                case VACCINATION -> "Tiêm phòng";
                case DEWORMING -> "Tẩy giun";
                case FARRIER -> "Kiểm tra móng";
            };
            var task = new Task(c.getType().name(), c.getId(), label, Patient.of(c.getHorse()), c.getStatus().name());
            careSlots.stream().filter(s -> s.date.equals(c.getDueDate())).findFirst()
                    .ifPresentOrElse(s -> s.tasks.add(task), () -> pending.add(task));
        }
        for (var i : incidents.findByDutyVet_IdAndReportedAtBetweenOrderByReportedAt(id,
                start.atStartOfDay(), end.atTime(LocalTime.MAX))) {
            slots.stream().filter(s -> s.date.equals(i.getReportedAt().toLocalDate())
                    && s.shift == VetDutyService.slot(i.getReportedAt().toLocalTime())).findFirst()
                    .ifPresent(s -> s.tasks.add(new Task("INCIDENT", i.getId(), i.getIncidentType().label(),
                            Patient.of(i.getHorse()), i.getStatus().name())));
        }
        return new Week(id, vet.getFullName(), start, patients, slots, pending, dailyChecks, attention);
    }
}
