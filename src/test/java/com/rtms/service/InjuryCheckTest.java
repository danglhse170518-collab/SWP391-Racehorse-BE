package com.rtms.service;

import com.rtms.entity.InjuryCheck.*;
import com.rtms.exception.ApiException;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.PreventiveCare;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Clock;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.*;

class InjuryCheckTest extends TrainingTestBase {
    @Autowired Clock clock;

    @Test
    void regularCheckRejectsClosedHoursAndSunday() {
        emergency.place(horse.getId(), vet.getId(), "Chấn thương");
        var service = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(injuryChecks);
        try {
            for (var time : java.util.List.of(TODAY.atTime(7, 59), TODAY.atTime(12, 0),
                    TODAY.atTime(17, 0), SUNDAY.atTime(10, 0))) {
                var at = Clock.fixed(time.atZone(clock.getZone()).toInstant(), clock.getZone());
                org.springframework.test.util.ReflectionTestUtils.setField(service, "clock", at);
                assertThatThrownBy(() -> injuryChecks.submitCurrent(horse.getId(), vet.getId(),
                        clearChecklist(), null, null, null)).isInstanceOf(ApiException.class);
            }
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(service, "clock", clock);
        }
    }

    @Test
    void plansVaryByShiftAndStagePreservingTheOriginalCheck() {
        var id = horse.getId();
        var doctor = vet.getId();
        var today = LocalDate.now(clock);
        var morning = com.rtms.entity.enums.ShiftType.MORNING;
        var afternoon = com.rtms.entity.enums.ShiftType.AFTERNOON;
        emergency.place(id, doctor, "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(today.atTime(8, 0));
        var first = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Theo dõi ban đầu", morning, today, java.util.List.of("Băng chân")));
        var pm = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Theo dõi ban đầu", afternoon, today, java.util.List.of("Dáng đứng")));
        var next = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Phục hồi", morning, today.plusDays(1), java.util.List.of("Vận động")));
        var form = new InjuryCheckService.Form(null, null, null, null, null, Decision.CONTINUE_MONITORING,
                "Ghi nhận", java.util.List.of(new InjuryCheckService.Item("Băng chân", Finding.NORMAL, null)));
        var saved = injuryChecks.submit(id, doctor, form, first.id());
        assertThat(saved.template().id()).isEqualTo(first.id());
        em.flush();
        em.clear();
        var week = injuryChecks.week(id, today);
        var shifts = week.days().getFirst().shifts();
        assertThat(shifts).hasSize(2);
        assertThat(shifts.getFirst().status()).isEqualTo("DONE");
        assertThat(shifts.getLast().template().id()).isEqualTo(pm.id());
        assertThat(shifts.getLast().status()).isEqualTo("UPCOMING");
        assertThat(week.days().get(1).shifts().getFirst().template().id()).isEqualTo(next.id());
        var replacement = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Theo dõi thêm", morning, today, java.util.List.of("Mục mới")));
        assertThat(injuryChecks.week(id, today).history().getFirst().template().id()).isEqualTo(first.id());
        assertThat(injuryChecks.week(id, today).days().getFirst().shifts().getFirst().status()).isEqualTo("DONE");
        assertThatThrownBy(() -> injuryChecks.submit(id, doctor, form, first.id())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> injuryChecks.submit(id, doctor, form, replacement.id())).isInstanceOf(ApiException.class);
    }

    @Autowired jakarta.persistence.EntityManager em;

    @Test
    void customItemsBelongToOneVersionAndDoNotChangeEarlierChecks() {
        var id = horse.getId();
        var vetId = vet.getId();
        emergency.place(id, vetId, "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(TODAY.minusDays(1).atTime(8, 0));
        var extra = new InjuryCheckService.Item("  Mục riêng  ", Finding.ABNORMAL, "Ghi chú lần đầu");
        var first = injuryChecks.supplement(id, vetId, new InjuryCheckService.Form(null, null, null, null, null,
                Decision.CONTINUE_MONITORING, "Lần 1", java.util.List.of(extra)), null, TODAY.minusDays(1), ShiftType.MORNING);
        injuryChecks.submit(id, vetId, new InjuryCheckService.Form(Finding.NORMAL, null, null, null, null,
                Decision.REQUEST_REVIEW, "Lần 2"));
        em.flush();
        em.clear();
        var history = injuryChecks.week(id, LocalDate.now(clock)).history();
        assertThat(history).hasSize(2);
        assertThat(history.getFirst().answers().items()).isEmpty();
        assertThat(history.getLast().id()).isEqualTo(first.id());
        assertThat(history.getLast().answers().items()).containsExactly(
                new InjuryCheckService.Item("Mục riêng", Finding.ABNORMAL, "Ghi chú lần đầu"));
        assertThat(history.getLast().answers().appetite()).isEqualTo(Finding.NOT_ASSESSED);
    }

    @Test
    void extraFindingsCannotBypassClearanceAndLabelsMustBeUnique() {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        var ok = Finding.NORMAL;
        var extra = new InjuryCheckService.Item("Dáng đứng", Finding.ABNORMAL, null);
        for (var form : java.util.List.of(
                new InjuryCheckService.Form(ok, ok, ok, ok, ok, Decision.READY_FOR_CLEARANCE, "Ghi chú", java.util.List.of(extra)),
                new InjuryCheckService.Form(null, null, null, null, null, Decision.READY_FOR_CLEARANCE,
                        "Ghi chú", java.util.List.of(new InjuryCheckService.Item("Riêng", ok, null))),
                new InjuryCheckService.Form(null, null, null, null, null, Decision.CONTINUE_MONITORING, "Trống"),
                new InjuryCheckService.Form(ok, null, null, null, null, Decision.CONTINUE_MONITORING, "Trùng",
                        java.util.List.of(extra, new InjuryCheckService.Item(" DÁNG   ĐỨNG ", ok, null))))) {
            assertThatThrownBy(() -> injuryChecks.submit(id, vet.getId(), form)).isInstanceOf(ApiException.class);
        }
    }

    @Autowired com.rtms.repository.TrainingLockRepository locks;
    @Autowired EmergencyTrainingLockService emergency;
    @Autowired VetTimetableService timetable;

    @Test
    void supplementBelongsToMissedWeekAndCannotCountForToday() {
        var id = horse.getId();
        var date = TODAY.minusWeeks(1);
        emergency.place(id, vet.getId(), "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(date.atTime(8, 0));
        var entry = injuryChecks.supplement(id, vet.getId(), clearChecklist(), null, date, ShiftType.MORNING);
        assertThat(entry.supplemental()).isTrue();
        assertThat(entry.checkDate()).isEqualTo(date);
        assertThat(entry.shift()).isEqualTo(ShiftType.MORNING);
        assertThat(entry.checkedAt().toLocalDate()).isEqualTo(TODAY);
        assertThat(injuryChecks.week(id, TODAY).history()).isEmpty();
        assertThat(injuryChecks.week(id, date).history()).extracting(InjuryCheckService.Entry::id).containsExactly(entry.id());
        assertThat(timetable.week(date, null, auth(vet)).dailyChecks())
                .anyMatch(c -> c.horseId().equals(id) && c.date().equals(date) && c.status().equals("DONE"));
        assertThatThrownBy(() -> injuryChecks.requireClearance(id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> injuryChecks.supplement(id, vet.getId(), clearChecklist(), null, date, ShiftType.MORNING))
                .isInstanceOf(ApiException.class);
    }

    @Autowired com.rtms.repository.InjuryCheckPlanRepository templates;

    @Test
    void supplementUsesTheTemplateInEffectOnTheMissedDay() {
        var id = horse.getId();
        var doctor = vet.getId();
        var yesterday = TODAY.minusDays(1);
        emergency.place(id, doctor, "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(yesterday.atTime(8, 0));
        var original = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Theo dõi", ShiftType.MORNING, TODAY, java.util.List.of("Băng chân")));
        org.springframework.test.util.ReflectionTestUtils.setField(templates.findById(original.id()).orElseThrow(),
                "effectiveFrom", yesterday);
        var replacement = injuryChecks.plan(id, doctor, new InjuryCheckService.PlanRequest(
                "Phục hồi", ShiftType.MORNING, TODAY, java.util.List.of("Vận động")));
        var form = new InjuryCheckService.Form(null, null, null, null, null, Decision.CONTINUE_MONITORING,
                "Ghi bổ sung", java.util.List.of(new InjuryCheckService.Item("Băng chân", Finding.NORMAL, null)));
        var saved = injuryChecks.supplement(id, doctor, form, original.id(), yesterday, ShiftType.MORNING);
        em.flush();
        em.clear();
        var week = injuryChecks.week(id, TODAY);
        assertThat(week.history().getFirst().template().id()).isEqualTo(original.id());
        assertThat(week.history().getFirst().checkDate()).isEqualTo(yesterday);
        assertThat(week.days()).anyMatch(day -> day.date().equals(yesterday) && saved.id().equals(day.checkId())
                && day.shifts().getFirst().status().equals("DONE"));
        assertThat(week.days()).anyMatch(day -> day.date().equals(TODAY) && day.status().equals("DUE")
                && day.shifts().getFirst().template().id().equals(replacement.id()));
    }

    @Test
    void rejectFutureAndOutOfEpisodeChecks() {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(TODAY.atTime(8, 0));
        for (var day : java.util.List.of(TODAY.minusDays(1), TODAY, THURSDAY)) {
            assertThatThrownBy(() -> injuryChecks.supplement(id, vet.getId(), clearChecklist(), null, day, ShiftType.AFTERNOON))
                    .isInstanceOf(ApiException.class);
        }
        assertThatThrownBy(() -> injuryChecks.submitCurrent(id, vet.getId(), clearChecklist(), null, THURSDAY, ShiftType.MORNING))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> injuryChecks.submitCurrent(id, vet.getId(), clearChecklist(), null, TODAY, ShiftType.AFTERNOON))
                .isInstanceOf(ApiException.class);
        assertThat(injuryChecks.week(id, TODAY).history()).isEmpty();
    }

    @Autowired PreventiveCareService preventive;
    @Autowired com.rtms.repository.PreventiveCareRepository careRepo;

    @Test
    void preventiveCareCannotCompleteEarlyButAllowsOverdue() {
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var item = careRepo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.DEWORMING)
                .status(PreventiveCare.Status.SCHEDULED).dueDate(today.minusDays(1)).build());
        assertThat(preventive.complete(item.getId(), vet.getId()).status()).isEqualTo(PreventiveCare.Status.COMPLETED);
        var future = careRepo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.DEWORMING)
                .status(PreventiveCare.Status.SCHEDULED).dueDate(today.plusDays(1)).build());
        assertThatThrownBy(() -> preventive.complete(future.getId(), vet.getId())).isInstanceOf(ApiException.class);
        assertThat(future.getStatus()).isEqualTo(PreventiveCare.Status.SCHEDULED);
    }

    @Test
    void pendingVaccinationAndDewormingStayUniqueIndependently() {
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var monday = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        var schedule = new PreventiveCareService.DatesRequest(monday, 90, null);
        for (var type : java.util.List.of(PreventiveCare.Type.VACCINATION, PreventiveCare.Type.DEWORMING)) {
            var request = new PreventiveCareService.CreateRequest(horse.getId(), type, schedule);
            var original = preventive.create(request);
            assertThatThrownBy(() -> preventive.create(request))
                    .isInstanceOfSatisfying(ApiException.class,
                            error -> assertThat(error.getStatus()).isEqualTo(org.springframework.http.HttpStatus.CONFLICT));
            assertThat(preventive.list(horse.getId(), PreventiveCare.Status.SCHEDULED))
                    .filteredOn(item -> item.type() == type).extracting(PreventiveCareService.View::id)
                    .containsExactly(original.id());
        }
    }

    @Test
    void completingAnOldDuplicateReusesTheExistingNextAppointment() {
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var legacy = careRepo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.DEWORMING)
                .status(PreventiveCare.Status.SCHEDULED).dueDate(today.minusDays(1)).repeatEveryDays(90).build());
        var next = careRepo.save(PreventiveCare.builder().horse(horse).type(PreventiveCare.Type.DEWORMING)
                .status(PreventiveCare.Status.SCHEDULED).dueDate(today.plusDays(2)).build());
        assertThat(preventive.complete(legacy.getId(), vet.getId()).nextScheduleId()).isEqualTo(next.getId());
        assertThat(preventive.list(horse.getId(), PreventiveCare.Status.SCHEDULED))
                .extracting(PreventiveCareService.View::id).containsExactly(next.getId());
    }

    @Test
    void dailyReviewKeepsHistoryAndNeverUnlocksAutomatically() {
        var id = horse.getId();
        var today = LocalDate.now(clock);
        emergency.place(id, vet.getId(), "Chấn thương");
        locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst().setPlacedAt(today.minusDays(1).atTime(8, 0));
        assertThat(timetable.week(today, null, auth(vet)).dailyChecks())
                .anyMatch(c -> c.horseId().equals(id) && c.date().equals(today.minusDays(1)) && c.status().equals("MISSED"));
        assertThat(timetable.week(today, null, auth(vet)).dailyChecks())
                .anyMatch(c -> c.horseId().equals(id) && c.date().equals(today) && c.status().equals("DUE"));
        var ok = Finding.NORMAL;
        var first = new InjuryCheckService.Form(ok, ok, Finding.ABNORMAL, ok, Finding.NOT_ASSESSED,
                Decision.CONTINUE_MONITORING, "Theo dõi thêm");
        injuryChecks.supplement(id, vet.getId(), first, null, today.minusDays(1), ShiftType.MORNING);
        assertThatThrownBy(() -> injuryChecks.requireClearance(id)).isInstanceOf(ApiException.class);
        injuryChecks.submit(id, vet.getId(), clearChecklist());
        injuryChecks.requireClearance(id);
        var week = injuryChecks.week(id, today);
        assertThat(week.history()).hasSize(2);
        assertThat(week.days()).anyMatch(c -> c.date().equals(today) && c.status().equals("DONE"));
        assertThat(horse.isTrainingLocked()).isTrue();
        assertThat(emergency.lift(id, vet.getId(), "Đã kiểm tra").trainingLocked()).isFalse();
        assertThat(horse.isTrainingLocked()).isFalse();
    }

    @Test
    void incompleteObservationCannotBeMarkedReady() {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        var ok = Finding.NORMAL;
        var form = new InjuryCheckService.Form(ok, ok, ok, ok, Finding.NOT_ASSESSED,
                Decision.READY_FOR_CLEARANCE, "Chưa kiểm tra xong");
        assertThatThrownBy(() -> injuryChecks.submit(id, vet.getId(), form)).isInstanceOf(ApiException.class);
    }
}
