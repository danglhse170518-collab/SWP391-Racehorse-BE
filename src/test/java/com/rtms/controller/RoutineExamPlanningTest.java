package com.rtms.controller;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.*;
import com.rtms.service.RoutineExamPlanningService;
import com.rtms.service.RoutineExamScheduleService;
import com.rtms.service.TrainingTestBase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class RoutineExamPlanningTest extends TrainingTestBase {
    private static final String PLANS = "/api/routine-exams/plans";
    private static final String SCHEDULE = "/api/routine-exams/schedule";
    private final LocalDate monday = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).with(DayOfWeek.MONDAY);
    @Autowired MockMvc mvc;
    @Autowired RoutineExamPlanningService planning;
    @Autowired RoutineExamScheduleService schedule;
    @Autowired RoutineExamRoundRepository rounds;
    @Autowired VetShiftRepository shifts;
    @Autowired ClubHolidayRepository holidays;
    @Autowired EntityManager em;

    private RequestPostProcessor as(User user) {
        var me = auth(user);
        return authentication(new UsernamePasswordAuthenticationToken(me, null, me.authorities()));
    }

    private String planPath() {
        return PLANS + "/" + horse.getStall().getArea().getId();
    }

    private String body(int weeks, String days) {
        return """
                {"startDate":"%s","intervalWeeks":%d,"shifts":{%s}}
                """.formatted(monday.plusWeeks(1), weeks, days);
    }

    @Test
    void managerSeesUnconfiguredAreasAndCanStopOneWithoutChangingAnother() throws Exception {
        var second = areas.save(StableArea.builder().name("Khu riêng").medicineStore(false).build());
        var store = areas.save(StableArea.builder().name("Kho riêng").medicineStore(true).build());
        mvc.perform(get(PLANS).with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.areas[*].id", org.hamcrest.Matchers.hasItem(second.getId())))
                .andExpect(jsonPath("$.areas[*].id", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(store.getId()))));
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isOk());
        mvc.perform(put(PLANS + "/" + second.getId()).with(as(manager)).contentType("application/json")
                .content(body(1, "\"MONDAY\":\"AFTERNOON\""))).andExpect(status().isOk());
        assertThat(planning.overview().plans()).hasSize(2);
        mvc.perform(delete(planPath()).with(as(manager))).andExpect(status().isNoContent());
        mvc.perform(get(PLANS).with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.plans.length()").value(1))
                .andExpect(jsonPath("$.plans[0].areaId").value(second.getId()))
                .andExpect(jsonPath("$.plans[0].shifts.MONDAY").value("AFTERNOON"))
                .andExpect(jsonPath("$.rounds[0].areaId").value(second.getId()));
    }

    private String weekly() {
        return body(1, "\"MONDAY\":\"MORNING\"");
    }

    @Test
    void onlyManagersCanConfigureAndMustChooseValidDays() throws Exception {
        mvc.perform(get(PLANS).with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(put(planPath()).with(as(vet)).contentType("application/json").content(weekly()))
                .andExpect(status().isForbidden());
        for (String invalid : List.of(body(0, "\"MONDAY\":\"MORNING\""), body(1, ""), body(2, "\"MONDAY\":\"MORNING\""), body(1, "\"THURSDAY\":\"AFTERNOON\""), body(1, "\"SUNDAY\":\"MORNING\""))) {
            mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest());
        }
        var store = areas.save(StableArea.builder().name("Kho kế hoạch").medicineStore(true).build());
        mvc.perform(put(PLANS + "/" + store.getId()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyMondaysPersistAndGenerationIsIdempotent() throws Exception {
        var first = monday.plusWeeks(1);
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.shifts.THURSDAY").doesNotExist());
        em.flush();
        em.clear();
        mvc.perform(get(PLANS).with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.plans[0].shifts.MONDAY").value("MORNING"));
        for (int i : List.of(0, 0, 1, 2)) planning.generateWeek(first.plusWeeks(i));
        var scheduled = rounds.inRange(first, first.plusDays(20));
        assertThat(scheduled).extracting(RoutineExamRound::getScheduledFor)
                .containsExactly(first, first.plusDays(7), first.plusDays(14));
        assertThat(scheduled).extracting(RoutineExamRound::getShiftType)
                .containsExactly(ShiftType.MORNING, ShiftType.MORNING, ShiftType.MORNING);
    }

    @Test
    void sundayReminderFollowsTheActualShiftAndSkipsOtherDoctors() throws Exception {
        LocalDate date = monday.plusWeeks(1);
        var second = user("next-shift@vet.test", RoleCode.VETERINARIAN);
        var morning = shifts.save(new VetShift(vet, date, ShiftType.MORNING));
        shifts.save(new VetShift(second, date, ShiftType.AFTERNOON));
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isOk());
        schedule.sendDueReminders(date.minusDays(2));
        assertThat(titlesOf(vet)).isEmpty();
        schedule.sendDueReminders(date.minusDays(1));
        schedule.sendDueReminders(date.minusDays(1));
        assertThat(titlesOf(vet)).containsExactly("Lịch khám định kỳ");
        assertThat(titlesOf(second)).isEmpty();
        morning.setVet(second);
        schedule.sendDueReminders(date.minusDays(1));
        assertThat(titlesOf(second)).containsExactly("Lịch khám định kỳ");
        assertThat(planning.calendarBetween(date, date).getFirst().assignedTo(vet.getId())).isFalse();
    }

    @Test
    void changingAndStoppingAPlanRemovesUnusedUpcomingRounds() throws Exception {
        var first = monday.plusWeeks(1);
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isOk());
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json")
                        .content(body(1, "\"MONDAY\":\"AFTERNOON\""))).andExpect(status().isOk());
        assertThat(rounds.inRange(first, first)).singleElement()
                .satisfies(r -> assertThat(r.getShiftType()).isEqualTo(ShiftType.AFTERNOON));
        mvc.perform(delete(planPath()).with(as(manager))).andExpect(status().isNoContent());
        planning.generateWeek(first);
        assertThat(rounds.inRange(first, first.plusDays(6))).isEmpty();
    }

    @Test
    void allOnDutyVetsAreNotifiedAndCanShareTheRoundButOnlyOneExamIsSaved() throws Exception {
        var second = user("same-shift@vet.test", RoleCode.VETERINARIAN);
        var offDuty = user("off-duty@vet.test", RoleCode.VETERINARIAN);
        shifts.save(new VetShift(vet, monday, ShiftType.MORNING));
        shifts.save(new VetShift(second, monday, ShiftType.MORNING));
        shifts.save(new VetShift(offDuty, monday, ShiftType.AFTERNOON));
        rounds.save(new RoutineExamRound(horse.getStall().getArea(), monday, ShiftType.MORNING));
        schedule.sendDueReminders(monday.minusDays(1));
        schedule.sendDueReminders(monday.minusDays(1));
        assertThat(titlesOf(offDuty)).isEmpty();
        for (User doctor : List.of(vet, second)) {
            assertThat(titlesOf(doctor)).containsExactly("Lịch khám định kỳ");
            mvc.perform(get("/api/routine-exams/reminders").with(as(doctor)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
            mvc.perform(get(SCHEDULE).with(as(doctor)))
                    .andExpect(jsonPath("$.items[0].onDuty.length()").value(2));
        }
        var path = "/api/horses/" + horse.getId() + "/routine-exams";
        var exam = """
                {"weightKg":480,"healthStatus":"ELIGIBLE","stallId":%d,"scheduledFor":"%s"}
                """.formatted(horse.getStall().getId(), monday);
        mvc.perform(post(path).with(as(second)).contentType("application/json").content(exam))
                .andExpect(status().isCreated());
        mvc.perform(get(SCHEDULE).with(as(vet))).andExpect(jsonPath("$.items[0].status").value("COMPLETED"));
        mvc.perform(post(path).with(as(vet)).contentType("application/json").content(exam))
                .andExpect(status().isConflict());
        assertThat(medicalRecords.findScheduledResults(List.of(monday))).hasSize(1);
    }

    @Test
    void missingDutyGoesToManagerThenNewDutyReceivesOneReminder() {
        LocalDate date = monday.plusWeeks(1);
        rounds.save(new RoutineExamRound(horse.getStall().getArea(), date, ShiftType.MORNING));
        schedule.sendDueReminders(date.minusDays(1));
        schedule.sendDueReminders(date.minusDays(1));
        assertThat(titlesOf(manager)).containsExactly("Cần phân công lịch khám định kỳ");
        assertThat(titlesOf(vet)).isEmpty();
        shifts.save(new VetShift(vet, date, ShiftType.MORNING));
        schedule.sendDueReminders(date.minusDays(1));
        assertThat(titlesOf(vet)).containsExactly("Lịch khám định kỳ");
    }

    @Test
    void holidayAddedAfterGenerationDoesNotRequestAnImpossibleDutyShift() throws Exception {
        var first = monday.plusWeeks(1);
        mvc.perform(put(planPath()).with(as(manager)).contentType("application/json").content(weekly()))
                .andExpect(status().isOk());
        holidays.save(new ClubHoliday(first, "Ngày nghỉ"));
        assertThat(planning.calendarBetween(first, first)).isEmpty();
        schedule.sendDueReminders(first.minusDays(1));
        assertThat(titlesOf(manager)).isEmpty();
        assertThat(titlesOf(vet)).isEmpty();
        holidays.deleteById(first);
        assertThat(planning.calendarBetween(first, first)).hasSize(1);
    }

    @Test
    void onlyDutyVetCanViewAndCompleteScheduledExams() throws Exception {
        var other = user("another@vet.test", RoleCode.VETERINARIAN);
        shifts.save(new VetShift(vet, monday, ShiftType.MORNING));
        rounds.save(new RoutineExamRound(horse.getStall().getArea(), monday, ShiftType.MORNING));
        mvc.perform(get(SCHEDULE).with(as(other))).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(SCHEDULE).with(as(vet))).andExpect(jsonPath("$.items[0].shiftType").value("MORNING"));
        mvc.perform(post("/api/horses/" + horse.getId() + "/routine-exams").with(as(other))
                        .contentType("application/json").content("""
                        {"weightKg":485,"healthStatus":"ELIGIBLE","stallId":%d,"scheduledFor":"%s"}
                        """.formatted(horse.getStall().getId(), monday)))
                .andExpect(status().isForbidden());
        assertThat(medicalRecords.existsByHorse_IdAndRoutineScheduledFor(horse.getId(), monday)).isFalse();
    }
}
