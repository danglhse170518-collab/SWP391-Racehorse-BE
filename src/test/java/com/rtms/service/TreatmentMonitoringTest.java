package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.*;
import static org.assertj.core.api.Assertions.*;

class TreatmentMonitoringTest extends TrainingTestBase {
    @Autowired TreatmentMonitoringService monitoring;
    @Autowired HorseTreatmentService treatment;
    @Autowired VetTimetableService schedule;
    @Autowired ObjectMapper json;

    private void assess(String parameters) throws Exception {
        horse.setTreatmentFollowUp(true);
        var request = json.readValue("{\"diagnosis\":\"Test\",\"recovered\":false," + parameters + "}", TreatmentExamRequest.class);
        treatment.record(horse.getId(), auth(vet), request);
    }

    @Test void intervalIsBoundedAndFollowsSelectedShift() throws Exception {
        assess("""
                "monitoring":{"mode":"INTERVAL","startDate":"%s","endDate":"%s","intervalDays":2,"shiftType":"AFTERNOON"}
                """.formatted(TODAY, TODAY.plusDays(8)));
        var week = schedule.week(TODAY, null, auth(vet));
        assertThat(week.dailyChecks()).extracting(InjuryCheckService.Daily::date).containsExactly(TODAY, FRIDAY);
        assertThat(week.slots().stream().filter(s -> s.tasks().stream().anyMatch(x -> x.type().equals("PRIMARY_CARE"))))
                .hasSize(2).allMatch(s -> s.shift() == ShiftType.AFTERNOON);
        assertThat(schedule.week(MONDAY, null, auth(vet)).dailyChecks()).hasSize(2);
        assertThat(schedule.week(MONDAY.plusWeeks(1), null, auth(vet)).dailyChecks()).isEmpty();
    }

    // Mô phỏng kế hoạch hằng ngày đã lưu trước khi chuyển việc ghi nhận sang Groom.
    private void legacyDailyPlan(ShiftType shift) {
        horse.setTreatmentFollowUp(true);
        var exam = medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(TODAY.atTime(9, 0)).diagnosis("Theo dõi").build());
        planRepo.save(TreatmentMonitoringPlan.builder().record(exam).mode(TreatmentMonitoringPlan.Mode.DAILY)
                .startDate(TODAY).endDate(FRIDAY).intervalDays(1).shiftType(shift).build());
    }

    @Test void expiredPlansAlertOnlyOnceAndDoNotClearHorse() {
        legacyDailyPlan(ShiftType.MORNING);
        assertThat(schedule.week(TODAY, null, auth(vet)).dailyChecks()).isEmpty();
        var repo = planRepo.findByRecord_Id(monitoring.latest(horse.getId()).getId()).orElseThrow();
        org.springframework.test.util.ReflectionTestUtils.setField(repo, "startDate", TODAY.minusDays(4));
        org.springframework.test.util.ReflectionTestUtils.setField(repo, "endDate", TODAY.minusDays(1));
        assertThat(monitoring.current(horse.getId()).status()).isEqualTo("REVIEW_REQUIRED");
        assertThatThrownBy(() -> injuryChecks.submit(horse.getId(), vet.getId(), clearChecklist()))
                .isInstanceOf(ApiException.class);
        monitoring.remind();
        monitoring.remind();
        assertThat(titlesOf(vet)).containsOnlyOnce("Hết thời gian theo dõi, cần đánh giá");
        assertThat(horse.getTreatmentFollowUp()).isTrue();
    }

    @Autowired com.rtms.repository.TreatmentMonitoringPlanRepository planRepo;

    @Test void appointmentReplacesDailyTasksAndBecomesOverdue() throws Exception {
        assess("""
                "followUpDate":"%s","monitoring":{"mode":"APPOINTMENT","shiftType":"MORNING"}
                """.formatted(THURSDAY));
        assertThat(schedule.week(TODAY, null, auth(vet)).dailyChecks()).isEmpty();
        monitoring.latest(horse.getId()).setFollowUpDate(TODAY.minusDays(1));
        assertThat(schedule.week(TODAY, null, auth(vet)).attention()).anyMatch(t -> t.type().equals("OVERDUE"));
    }

    @Test void appointmentCannotBeCompletedBeforeTheScheduledShift() throws Exception {
        assess("""
                "followUpDate":"%s","monitoring":{"mode":"APPOINTMENT","shiftType":"AFTERNOON"}
                """.formatted(TODAY));
        var request = json.readValue("""
                {"diagnosis":"Test","recovered":true,"monitoring":{"mode":"NONE"}}
                """, TreatmentExamRequest.class);
        assertThatThrownBy(() -> treatment.record(horse.getId(), auth(vet), request))
                .isInstanceOf(ApiException.class).hasMessageContaining("Chưa đến");
    }

    @Test void currentCheckMustBeDueEvenWithoutDateAndShift() throws Exception {
        legacyDailyPlan(ShiftType.AFTERNOON);
        assertThat(monitoring.current(horse.getId()).nextCheckDate()).isEqualTo(TODAY);
        assertThatThrownBy(() -> injuryChecks.submitCurrent(horse.getId(), vet.getId(), clearChecklist(), null, null, null))
                .isInstanceOf(ApiException.class);
    }

    @Test void appointmentHasNoOrdinaryChecklist() throws Exception {
        assess("""
                "followUpDate":"%s","monitoring":{"mode":"APPOINTMENT","shiftType":"MORNING"}
                """.formatted(THURSDAY));
        assertThatThrownBy(() -> injuryChecks.submit(horse.getId(), vet.getId(), clearChecklist()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> injuryChecks.clearance(horse.getId(), vet.getId(), clearChecklist(), null))
                .isInstanceOf(ApiException.class);
    }

    @Test void currentCheckCannotBeDuplicatedAndIntervalSkipsSunday() throws Exception {
        assess("""
                "monitoring":{"mode":"INTERVAL","startDate":"%s","endDate":"%s","intervalDays":2,"shiftType":"MORNING"}
                """.formatted(TODAY, TODAY.plusDays(8)));
        var id = horse.getId();
        var check = injuryChecks.submit(id, vet.getId(), clearChecklist());
        assertThat(monitoring.current(id).nextCheckDate()).isEqualTo(FRIDAY);
        assertThat(injuryChecks.week(id, TODAY).days()).extracting(InjuryCheckService.Daily::date).containsExactly(TODAY, FRIDAY);
        assertThat(injuryChecks.week(id, TODAY).history()).extracting(InjuryCheckService.Entry::id).containsExactly(check.id());
        assertThatThrownBy(() -> injuryChecks.submit(id, vet.getId(), clearChecklist())).isInstanceOf(ApiException.class);
    }

    @Test void queueOnlyShowsAssignedHorses() {
        horse.setTreatmentFollowUp(true);
        assertThat(treatment.queue(vet.getId(), 0, 20).items()).anyMatch(h -> h.id().equals(horse.getId()));
        assertThat(treatment.queue(trainer.getId(), 0, 20).items()).noneMatch(h -> h.id().equals(horse.getId()));
    }

    @Test void intervalGapCannotBeFilledAndNextDateSkipsSunday() throws Exception {
        assess("""
                "monitoring":{"mode":"INTERVAL","startDate":"%s","endDate":"%s","intervalDays":5,"shiftType":"MORNING"}
                """.formatted(TODAY, TODAY.plusDays(10)));
        var plan = monitoring.plan(monitoring.latest(horse.getId()));
        org.springframework.test.util.ReflectionTestUtils.setField(plan, "startDate", TODAY.minusDays(1));
        assertThat(monitoring.current(horse.getId()).nextCheckDate()).isEqualTo(TODAY.plusDays(9));
        assertThatThrownBy(() -> injuryChecks.submitCurrent(horse.getId(), vet.getId(), clearChecklist(), null,
                TODAY, ShiftType.MORNING)).isInstanceOf(ApiException.class);
    }

    @Test void newDailyVetPlanCannotReplaceTheAppointment() {
        assertThatThrownBy(() -> assess("""
                "monitoring":{"mode":"DAILY","startDate":"%s","endDate":"%s","shiftType":"MORNING"}
                """.formatted(TODAY, FRIDAY))).isInstanceOf(ApiException.class).hasMessageContaining("tái khám");
    }

    @Test void cannotSilentlyStopOngoingTreatment() {
        assertThatThrownBy(() -> assess("\"monitoring\":{\"mode\":\"NONE\"}")).isInstanceOf(ApiException.class);
    }
}
