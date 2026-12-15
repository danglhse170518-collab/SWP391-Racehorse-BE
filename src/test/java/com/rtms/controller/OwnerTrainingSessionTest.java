package com.rtms.controller;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.service.TrainingSessionService;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** flow2-evaluation-visibility: chỉ số trong phản hồi, API chủ ngựa, che kết quả trước khi đánh giá, thông báo bác sĩ. */
class OwnerTrainingSessionTest extends TrainingControllerTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired com.rtms.repository.VetShiftRepository shifts;
    @Autowired jakarta.persistence.EntityManagerFactory emf;

    private final LocalDate today = TODAY;
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30));
    }

    private TrainingSession done(LocalDate date, LocalTime start, SessionIntensity i) {
        TrainingSession s = session(plan, date, start, 1400, i, SessionStatus.DONE);
        s.setCompletedAt(LocalDateTime.now().minusHours(1));
        return sessions.save(s);
    }

    private VitalSign vitals(TrainingSession s, int hr, String temp, String speed, LocalDateTime at) {
        VitalSign v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(hr)
                .temperatureC(new BigDecimal(temp)).speedKmh(new BigDecimal(speed)).build());
        // @CreationTimestamp ignores values set by the builder, so overwrite through a query-free update.
        return v;
    }

    private void evaluate(TrainingSession s) {
        sessionService.evaluate(s.getId(), new EvaluateSessionRequest(4, "Tốt", List.of("https://v.test/1")), auth(trainer));
    }

    // ---- 2. chỉ số trong phản hồi ----------------------------------------------------------------

    @Test
    void responseCarriesLatestVitals() throws Exception {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        vitals(s, 150, "38.0", "40.5", null);
        vitals(s, 160, "38.4", "42.0", null);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(trainer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heartRateBpm").value(160))
                .andExpect(jsonPath("$.temperatureC").value(38.4))
                .andExpect(jsonPath("$.speedKmh").value(42.0))
                .andExpect(jsonPath("$.vitalsRecordedAt").isNotEmpty())
                .andExpect(jsonPath("$.distanceM").value(1400));
    }

    @Test
    void responseVitalsAreNullWhenNoneRecorded() throws Exception {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.LIGHT);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(vet)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heartRateBpm").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.vitalsRecordedAt").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void evaluateWithoutVitalsSucceeds() {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.MEDIUM);
        var r = sessionService.evaluate(s.getId(), new EvaluateSessionRequest(5, null, null), auth(trainer));
        assertThat(r.rating()).isEqualTo(5);
        assertThat(r.heartRateBpm()).isNull();
        assertThat(r.speedKmh()).isNull();
    }

    @Test
    void boardQueryCountDoesNotGrowWithSessions() {
        TrainingSession first = done(today, LocalTime.of(6, 0), SessionIntensity.LIGHT);
        vitals(first, 120, "37.5", "30.0", null);
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        sessions.flush();
        stats.clear();
        sessionService.board(today, auth(trainer));
        long one = stats.getPrepareStatementCount();

        for (int i = 0; i < 4; i++) {
            TrainingSession s = done(today, LocalTime.of(7 + i, 0), SessionIntensity.LIGHT);
            vitals(s, 120 + i, "37.5", "30.0", null);
        }
        sessions.flush();
        stats.clear();
        assertThat(sessionService.board(today, auth(trainer))).hasSize(5);
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(one + 1);
    }

    // ---- 3. chủ ngựa ------------------------------------------------------------------------------

    @Test
    void ownerDoesNotSeeResultsBeforeEvaluationButSeesAfter() throws Exception {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        vitals(s, 160, "38.0", "41.0", null);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.distanceM").value(1400))
                .andExpect(jsonPath("$.rating").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.trainerComment").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.videoUrls").isEmpty())
                .andExpect(jsonPath("$.heartRateBpm").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.temperatureC").value(org.hamcrest.Matchers.nullValue()));

        evaluate(s);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(owner)))
                .andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.trainerComment").value("Tốt"))
                .andExpect(jsonPath("$.videoUrls[0]").value("https://v.test/1"))
                .andExpect(jsonPath("$.heartRateBpm").value(160));
    }

    @Test
    void trainingPlanDetailAlsoHidesResultsFromOwner() throws Exception {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        vitals(s, 160, "38.0", "41.0", null);
        mvc.perform(get("/api/training-plans/" + plan.getId()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions[0].heartRateBpm").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void ownerListsOwnHorseNewestFirstWithPaging() throws Exception {
        TrainingSession evaluated = done(today.minusDays(2), LocalTime.of(8, 0), SessionIntensity.LIGHT);
        evaluate(evaluated);
        session(plan, today.plusDays(2), LocalTime.of(8, 0), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession canceled = session(plan, today.plusDays(1), LocalTime.of(8, 0), 1200, SessionIntensity.LIGHT, SessionStatus.CANCELED);
        canceled.setCancelReason("Mưa");

        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions?size=2").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].status").value("PLANNED"))
                .andExpect(jsonPath("$.items[0].rating").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[1].cancelReason").value("Mưa"));
        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions?page=1&size=2").with(as(owner)))
                .andExpect(jsonPath("$.items[0].rating").value(4));
    }

    @Test
    void otherOwnerGets403AndSharedShiftDoesNotLeak() throws Exception {
        User other = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        Horse otherHorse = horse("HF2002", "Gió Núi", 5, HealthStatus.ELIGIBLE);
        otherHorse.setOwner(other);
        horses.save(otherHorse);
        TrainingPlan otherPlan = plan(otherHorse, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30));
        session(otherPlan, today.plusDays(1), LocalTime.of(8, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.plusDays(1), LocalTime.of(8, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        mvc.perform(get("/api/owner/horses/" + otherHorse.getId() + "/training-sessions").with(as(owner)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].horseId").value(horse.getId()));
        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions").with(as(trainer)))
                .andExpect(status().isForbidden());
    }

    // ---- 4. thông báo bác sĩ ------------------------------------------------------------------------

    @Test
    void shiftTypeOfStartTime() {
        assertThat(ShiftType.of(LocalTime.of(7, 59))).isEqualTo(ShiftType.MORNING);
        assertThat(ShiftType.of(LocalTime.of(12, 59))).isEqualTo(ShiftType.MORNING);
        assertThat(ShiftType.of(LocalTime.of(13, 0))).isEqualTo(ShiftType.AFTERNOON);
        assertThat(ShiftType.of(LocalTime.of(17, 0))).isEqualTo(ShiftType.AFTERNOON);
    }

    private long reviewCount(User u) {
        return titlesOf(u).stream().filter(t -> t.contains("vừa được đánh giá")).count();
    }

    @Test
    void responsibleVetOnlyIsNotifiedEvenForLightSession() {
        User otherVet = user("vet2@flow2.test", RoleCode.VETERINARIAN);
        evaluate(done(today, LocalTime.of(8, 0), SessionIntensity.LIGHT));
        assertThat(reviewCount(vet)).isEqualTo(1);
        assertThat(reviewCount(otherVet)).isZero();
    }

    @Test
    void horseWithoutVetNotifiesVetsOnDutyOfTheShift() {
        User onDuty = user("vet2@flow2.test", RoleCode.VETERINARIAN);
        User offDuty = user("vet3@flow2.test", RoleCode.VETERINARIAN);
        horse.setVet(null);
        horses.save(horse);
        shifts.save(new VetShift(onDuty, today, ShiftType.AFTERNOON));
        shifts.save(new VetShift(offDuty, today, ShiftType.MORNING));
        evaluate(done(today, LocalTime.of(14, 0), SessionIntensity.MEDIUM));
        assertThat(reviewCount(onDuty)).isEqualTo(1);
        assertThat(reviewCount(offDuty)).isZero();
        assertThat(reviewCount(vet)).isZero();
    }

    @Test
    void nobodyOnDutyOrNoStartTimeNotifiesAllActiveVets() {
        User other = user("vet2@flow2.test", RoleCode.VETERINARIAN);
        horse.setVet(null);
        horses.save(horse);
        evaluate(done(today, LocalTime.of(14, 0), SessionIntensity.LIGHT));
        assertThat(reviewCount(vet)).isEqualTo(1);
        assertThat(reviewCount(other)).isEqualTo(1);

        TrainingSession noTime = done(today, null, SessionIntensity.LIGHT);
        evaluate(noTime);
        assertThat(reviewCount(vet)).isEqualTo(2);
    }

    @Test
    void rejectedEvaluationNotifiesNobodyAndCompleteReminderStaysDistinct() {
        TrainingSession late = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        late.setCompletedAt(LocalDateTime.now().minusHours(49));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> evaluate(late));
        assertThat(reviewCount(vet)).isZero();

        TrainingSession heavy = session(plan, today, LocalTime.of(9, 0), 1400, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        sessionService.start(heavy.getId(), auth(trainer));
        sessionService.complete(heavy.getId(), auth(trainer));
        evaluate(heavy);
        assertThat(titlesOf(vet)).anyMatch(t -> t.startsWith("Cần nhập chỉ số sinh tồn"));
        assertThat(reviewCount(vet)).isEqualTo(1);
    }

    // ---- flow2-backend-fixes 5.1: chủ ngựa chỉ xem kết quả của ngựa mình (F2-10) ---------------------------

    @Test
    void anotherOwnerGets403OnDirectSessionIdEvenWhenEvaluated() throws Exception {
        User other = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(other))).andExpect(status().isForbidden());
        evaluate(s);
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(other))).andExpect(status().isForbidden());
        mvc.perform(get("/api/training-sessions/" + s.getId()).with(as(owner))).andExpect(status().isOk());
    }

    @Test
    void anotherOwnerGets403OnTheHorseListOfSomeoneElse() throws Exception {
        User other = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions").with(as(other))).andExpect(status().isForbidden());
    }

    @Test
    void doneButNotEvaluatedSessionLeaksNothingInTheOwnerListEither() throws Exception {
        TrainingSession s = done(today, LocalTime.of(8, 0), SessionIntensity.HEAVY);
        s.setRating(5);
        s.setTrainerComment("bí mật");
        sessions.save(s);
        vitals(s, 160, "38.0", "41.0", null);
        mvc.perform(get("/api/owner/horses/" + horse.getId() + "/training-sessions").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rating").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[0].trainerComment").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[0].videoUrls").isEmpty())
                .andExpect(jsonPath("$.items[0].heartRateBpm").value(org.hamcrest.Matchers.nullValue()));
    }
}
