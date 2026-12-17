package com.rtms.service;

import com.rtms.entity.InjuryCheck.*;
import com.rtms.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Clock;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.*;

class InjuryCheckTest extends TrainingTestBase {
    @Autowired Clock clock;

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
        assertThatThrownBy(() -> injuryChecks.submit(id, doctor, form, first.id())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> injuryChecks.submit(id, doctor, form, replacement.id())).isInstanceOf(ApiException.class);
    }

    @Autowired jakarta.persistence.EntityManager em;

    @Test
    void customItemsBelongToOneVersionAndDoNotChangeEarlierChecks() {
        var id = horse.getId();
        var vetId = vet.getId();
        emergency.place(id, vetId, "Chấn thương");
        var extra = new InjuryCheckService.Item("  Mục riêng  ", Finding.ABNORMAL, "Ghi chú lần đầu");
        var first = injuryChecks.submit(id, vetId, new InjuryCheckService.Form(null, null, null, null, null,
                Decision.CONTINUE_MONITORING, "Lần 1", java.util.List.of(extra)));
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
        injuryChecks.submit(id, vet.getId(), first);
        assertThatThrownBy(() -> injuryChecks.requireClearance(id)).isInstanceOf(ApiException.class);
        injuryChecks.submit(id, vet.getId(), clearChecklist());
        injuryChecks.requireClearance(id);
        var week = injuryChecks.week(id, today);
        assertThat(week.history()).hasSize(2);
        assertThat(week.days()).anyMatch(c -> c.date().equals(today) && c.status().equals("DONE"));
        assertThat(horse.isTrainingLocked()).isTrue();
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Chưa tái khám")).hasMessageContaining("tái khám");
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
