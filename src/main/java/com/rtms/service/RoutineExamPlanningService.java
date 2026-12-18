package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RoutineExamPlanRequest;
import com.rtms.dto.response.RoutineExamPlanningResponse;
import com.rtms.dto.response.RoutineExamPlanningResponse.Plan;
import com.rtms.dto.response.RoutineExamPlanningResponse.Round;
import com.rtms.dto.response.RoutineExamPlanningResponse.Vet;
import com.rtms.entity.*;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.ShiftType;
import com.rtms.exception.ApiException;
import com.rtms.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class RoutineExamPlanningService {
    static final String ZONE = "Asia/Ho_Chi_Minh";
    private final RoutineExamPlanRepository plans;
    private final RoutineExamRoundRepository rounds;
    private final MedicalRecordRepository exams;
    private final StableAreaRepository areas;
    private final VetShiftRepository shifts;
    private final ClubHolidayRepository holidays;
    private final VetShiftService calendar;
    private final UserRepository users;
    private final AuditLogService audit;
    private final NotificationRepository notifications;
    private final NotificationService messages;

    static LocalDate today() {
        return LocalDate.now(ZoneId.of(ZONE));
    }

    static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    @Transactional(readOnly = true)
    public RoutineExamPlanningResponse overview() {
        LocalDate today = today();
        return new RoutineExamPlanningResponse(today, plans.findAllByOrderByArea_Name().stream().map(Plan::from).toList(),
                calendarBetween(monday(today), monday(today).plusWeeks(1)),
                areas.findAllByMedicineStoreFalseOrderByNameAsc().stream()
                        .map(a -> new RoutineExamPlanningResponse.Area(a.getId(), a.getName())).toList());
    }

    public Plan save(Integer areaId, RoutineExamPlanRequest request, AuthUser actor) {
        calendar.lockCalendar();
        var area = areas.findById(areaId).filter(a -> !a.isMedicineStore())
                .orElseThrow(() -> ApiException.badRequest("Vui lòng chọn khu chuồng nuôi ngựa."));
        LocalDate today = today();
        if (request.intervalWeeks() != 1 || !request.shifts().keySet().equals(Set.of(DayOfWeek.MONDAY))) {
            throw ApiException.badRequest("Khám định kỳ chỉ xếp vào thứ Hai hằng tuần.");
        }
        var plan = plans.findByArea_Id(areaId).orElseGet(RoutineExamPlan::new);
        if (request.startDate().isBefore(today) && !request.startDate().equals(plan.getStartDate())) {
            throw ApiException.badRequest("Không thể đặt ngày bắt đầu mới trong quá khứ.");
        }
        plan.setArea(area);
        plan.setStartDate(request.startDate());
        plan.setUpdatedOn(today);
        plan.setIntervalWeeks(request.intervalWeeks());
        plan.getShifts().clear();
        plan.getShifts().putAll(request.shifts());
        plans.save(plan);
        reconcile(areaId, plan, today);
        audit.log(users.getReferenceById(actor.id()), "ROUTINE_PLAN_SAVE", "routine_exam_plans", plan.getId(),
                "Khu " + area.getName() + ", " + request);
        return Plan.from(plan);
    }

    public void remove(Integer areaId, AuthUser actor) {
        calendar.lockCalendar();
        var plan = plans.findByArea_Id(areaId).orElseThrow(() -> ApiException.notFound("Chưa cấu hình khu này."));
        reconcile(areaId, null, today());
        audit.log(users.getReferenceById(actor.id()), "ROUTINE_PLAN_REMOVE", "routine_exam_plans", plan.getId(),
                plan.getArea().getName());
        plans.delete(plan);
    }

    // Cùng khóa với thao tác sửa ca trực. Giữ lịch cũ nếu đã có phiếu, kể cả khi dừng lặp.
    private void reconcile(Integer areaId, RoutineExamPlan plan, LocalDate today) {
        LocalDate end = monday(today).plusWeeks(1);
        for (var round : rounds.inRange(today, end)) {
            if (!round.getArea().getId().equals(areaId)) continue;
            LocalDate date = round.getScheduledFor();
            ShiftType shift = plan == null ? null : plan.shiftOn(date);
            if (shift == round.getShiftType() || exams.existsByRoutineStall_Area_IdAndRoutineScheduledFor(areaId, date)) {
                continue;
            }
            if (shift == null) {
                rounds.delete(round);
            } else {
                round.setShiftType(shift);
            }
        }
        if (plan != null) materialize(plan, today, end);
    }

    // Sinh cả thứ Hai kế tiếp để Chủ nhật đã có dữ liệu cho thông báo trước một ngày.
    public void generateWeek(LocalDate date) {
        calendar.lockCalendar();
        LocalDate start = monday(date);
        for (var plan : plans.findAllByOrderByArea_Name()) {
            // Keep the previously chosen Monday shift when upgrading older recurring plans.
            if (plan.getIntervalWeeks() != 1 || !plan.getShifts().keySet().equals(Set.of(DayOfWeek.MONDAY))) {
                var shift = plan.getShifts().getOrDefault(DayOfWeek.MONDAY, ShiftType.MORNING);
                plan.setIntervalWeeks(1);
                plan.getShifts().clear();
                plan.getShifts().put(DayOfWeek.MONDAY, shift);
            }
            materialize(plan, start, start.plusWeeks(1));
        }
    }

    private void materialize(RoutineExamPlan plan, LocalDate start, LocalDate end) {
        for (var date = start; !date.isAfter(end); date = date.plusDays(1)) {
            var shift = plan.shiftOn(date);
            if (shift != null && rounds.findByScheduledForAndArea_Id(date, plan.getArea().getId()).isEmpty()) {
                rounds.save(new RoutineExamRound(plan.getArea(), date, shift));
            }
        }
    }

    private record Duty(LocalDate date, ShiftType shift) {}

    private Map<Duty, List<Vet>> roster(LocalDate from, LocalDate to) {
        var roster = new HashMap<Duty, List<Vet>>();
        for (var shift : shifts.calendar(from, to, null)) {
            if (shift.getShiftDate().getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            User vet = shift.getVet();
            if (vet.isActive() && vet.getRole().getCode() == RoleCode.VETERINARIAN && !vet.isLocked(LocalDateTime.now())) {
                var key = new Duty(shift.getShiftDate(), shift.getShiftType());
                roster.computeIfAbsent(key, k -> new ArrayList<>()).add(new Vet(vet.getId(), vet.getFullName()));
            }
        }
        return roster;
    }

    private Round describe(RoutineExamRound round, Map<Duty, List<Vet>> roster) {
        var onDuty = roster.getOrDefault(new Duty(round.getScheduledFor(), round.getShiftType()), List.of());
        return new Round(round.getId(), round.getArea().getId(), round.getArea().getName(), round.getScheduledFor(),
                round.getShiftType(), onDuty);
    }

    @Transactional(readOnly = true)
    public List<Round> calendarBetween(LocalDate start, LocalDate end) {
        var roster = roster(start, end);
        // Lịch nghỉ có thể thay đổi sau khi sinh lịch tuần. Không nhắc quản lý bổ sung ca vào ngày nghỉ.
        Set<LocalDate> closed = new HashSet<>();
        holidays.findAllById(start.datesUntil(end.plusDays(1)).toList()).forEach(h -> closed.add(h.getDate()));
        return rounds.inRange(start, end).stream()
                .filter(r -> r.getScheduledFor().getDayOfWeek() == DayOfWeek.MONDAY)
                .filter(r -> !closed.contains(r.getScheduledFor()))
                .map(r -> describe(r, roster)).toList();
    }

    void requireAssignment(Integer areaId, LocalDate date, Long vetId) {
        if (date.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw ApiException.conflict("Lịch khám định kỳ chỉ áp dụng vào thứ Hai.");
        }
        var round = rounds.findByScheduledForAndArea_Id(date, areaId)
                .orElseThrow(() -> ApiException.conflict("Không còn lịch khám cho khu này."));
        calendar.requireWorkday(date, round.getShiftType());
        if (!describe(round, roster(date, date)).assignedTo(vetId)) {
            throw ApiException.forbidden("Chỉ bác sĩ trực đúng ca này mới được lưu phiếu theo lịch.");
        }
    }

    static String reminderLink(Integer areaId, LocalDate date, ShiftType shift) {
        return "/horse-workflow.html?routineDate=" + date + "&areaId=" + areaId + "&shiftType=" + shift;
    }

    void reportMissingDuty(Round round) {
        String link = "/horse-workflow.html?routinePlan=" + round.areaId() + "&date=" + round.scheduledFor()
                + "&shiftType=" + round.shiftType();
        for (var manager : users.findByRole_CodeAndActiveTrue(RoleCode.CLUB_MANAGER)) {
            if (!notifications.existsByUser_IdAndLink(manager.getId(), link)) {
                messages.notify(manager, "Cần phân công lịch khám định kỳ",
                        round.areaName() + " ngày " + CareAccess.date(round.scheduledFor()) + " ca "
                                + (round.shiftType() == ShiftType.MORNING ? "sáng" : "chiều") + ". Vui lòng bổ sung ca trực.", link);
            }
        }
    }
}
