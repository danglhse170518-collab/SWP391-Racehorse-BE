package com.rtms.service;

import com.rtms.dto.request.CompleteSessionRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.GroomCoverage;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.GroomCoverageRepository;
import com.rtms.repository.TrainingSimulationRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** flow02-post-demo-backend: trình tự buổi tập, kết thúc sớm, luật công bố, xem trước người phụ trách, loại bài. */
class Flow02PostDemoTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired TrainingSimulationService simulations;
    @Autowired TrainingSimulationRunRepository runs;
    @Autowired TrainingRulesCatalog catalog;
    @Autowired GroomCoverageRepository coverages;

    @Autowired TrainingPlanService planService;

    private void saveDistance(TrainingSession s, UUID run, long ms, double metres) {
        var payload = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("distance", metres);
        var point = new com.rtms.dto.request.SaveSimulationBatchRequest.Point(ms, payload);
        simulations.saveBatch(s.getId(), new com.rtms.dto.request.SaveSimulationBatchRequest(run, java.util.List.of(point)), auth(trainer));
    }

    @Test
    void incompleteRunCannotBeHiddenOrReportedAsFull() {
        var s = stored(SessionStatus.IN_PROGRESS);
        s.setDistanceM(600);
        sessions.saveAndFlush(s);
        var run = simulations.start(s.getId(), auth(trainer)).runId();
        saveDistance(s, run, 1000L, 5);
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), (CompleteSessionRequest) null))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("COMPLETION_NOTE_REQUIRED"));
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest(null, run, 600)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("COMPLETION_NOTE_REQUIRED"));
        assertThat(s.getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
        var done = sessionService.complete(s.getId(), auth(trainer), "Dừng sớm");
        assertThat(done.status()).isEqualTo(SessionStatus.DONE);
        assertThat(done.distanceM()).isEqualTo(600);
        assertThat(simulations.getForSession(s.getId(), run, auth(trainer)).points().getLast().payload().get("distance").asDouble()).isEqualTo(5);
    }

    @Test
    void editUnderagePlanCannotIntroduceHeavySessions() {
        horse.setBirthDate(TODAY.minusYears(2).plusDays(1));
        horses.saveAndFlush(horse);
        plan.setHeavyPct(0);
        plan.setMinAgeYears(0);
        plans.saveAndFlush(plan);
        var edit = new com.rtms.dto.request.UpdateTrainingPlanRequest("Test", null, plan.getEndDate(), 3, 900, 1800, 60, 30, 10, plan.getVersion());
        assertThatThrownBy(() -> planService.update(plan.getId(), edit, auth(trainer)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("HEAVY_PLAN_UNDER_AGE"));
        assertThat(plan.getHeavyPct()).isZero();
    }

    @Test
    void editAtHeavyAgeBoundaryIsAllowed() {
        horse.setBirthDate(TODAY.minusYears(2));
        horses.saveAndFlush(horse);
        var edit = new com.rtms.dto.request.UpdateTrainingPlanRequest("Test", null, plan.getEndDate(), 3, 900, 1800, 60, 30, 10, plan.getVersion());
        assertThat(planService.update(plan.getId(), edit, auth(trainer)).heavyPct()).isEqualTo(10);
    }

    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(60));
    }

    private TrainingSession stored(SessionStatus status) {
        TrainingSession s = session(plan, TODAY, LocalTime.of(8, 0), 1600, SessionIntensity.LIGHT, status);
        s.setShift(ShiftType.MORNING);
        s.setGroom(groom);
        return sessions.save(s);
    }

    private static ApiException api(Throwable e) {
        return (ApiException) e;
    }

    // ---- A: trình tự ------------------------------------------------------------------------------------

    @Test
    void plannedSessionCannotBeCompletedUntilItIsStarted() {
        TrainingSession s = stored(SessionStatus.PLANNED);
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer))).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(api(e).getCode()).isEqualTo("SESSION_NOT_STARTED");
        });
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThatThrownBy(() -> simulations.start(s.getId(), auth(trainer)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("SESSION_NOT_STARTED"));
        assertThat(runs.count()).isZero();
    }

    @Test
    void completedSessionRejectsASecondCompletionAndSimulationWrites() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        sessionService.complete(s.getId(), auth(trainer));
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer))).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(api(e).getCode()).isEqualTo("SESSION_ALREADY_COMPLETED");
        });
        assertThatThrownBy(() -> simulations.start(s.getId(), auth(trainer)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("SIMULATION_SESSION_CLOSED"));
    }

    @Test
    void canceledSessionIsNotInProgress() {
        TrainingSession s = stored(SessionStatus.CANCELED);
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("SESSION_NOT_IN_PROGRESS"));
    }

    @Test
    void manualSessionWithoutARunCompletesWithoutNote() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        assertThat(sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest(null, null, null)).status())
                .isEqualTo(SessionStatus.DONE);
    }

    // ---- A: kết thúc sớm --------------------------------------------------------------------------------

    @Test
    void earlyFinishNeedsANoteAndKeepsTheSessionInProgressWhenMissing() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        UUID run = simulations.start(s.getId(), auth(trainer)).runId();
        saveDistance(s, run, 1000L, 900);
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest(" ", run, 900)))
                .satisfies(e -> {
                    assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(api(e).getCode()).isEqualTo("COMPLETION_NOTE_REQUIRED");
                });
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);

        var done = sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest("Ngựa mệt", run, 900));
        assertThat(done.status()).isEqualTo(SessionStatus.DONE);
        assertThat(done.completionNote()).isEqualTo("Ngựa mệt");
    }

    @Test
    void fullRunNeedsNoNoteAndCompletionClosesTheActiveRun() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        UUID run = simulations.start(s.getId(), auth(trainer)).runId();
        saveDistance(s, run, 1000L, 1600);
        assertThat(sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest(null, run, 1600)).status())
                .isEqualTo(SessionStatus.DONE);
        var stored = runs.findByRunId(run).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(SimulationRunStatus.CLOSED);
        assertThat(stored.getActiveSessionId()).isNull();
        assertThat(sessions.findById(s.getId()).orElseThrow().getDistanceM()).isEqualTo(1600);
    }

    @Test
    void runOfAnotherSessionAndHalfFilledPairsAreRefused() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        TrainingSession other = session(plan, TODAY.plusDays(1), LocalTime.of(8, 0), 1600, SessionIntensity.LIGHT,
                SessionStatus.IN_PROGRESS);
        UUID foreign = simulations.start(other.getId(), auth(trainer)).runId();
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest("x", foreign, 1600)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest("x", UUID.randomUUID(), null)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest("x", null, 900)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
    }

    // ---- B: luật công bố và chi tiết cảnh báo -----------------------------------------------------------

    @Test
    void rulesCatalogReadsTheSameValuesTheRulesEnforce() {
        var rules = catalog.current();
        assertThat(rules.distanceM().min()).isEqualTo(TrainingRules.MIN_DISTANCE_M).isEqualTo(200);
        assertThat(rules.distanceM().max()).isEqualTo(TrainingRules.MAX_DISTANCE_M).isEqualTo(5000);
        assertThat(rules.shifts()).extracting(s -> s.code()).containsExactly("MORNING", "AFTERNOON");
        assertThat(rules.shifts().get(0).start()).isEqualTo(LocalTime.of(8, 0));
        assertThat(rules.shifts().get(1).end()).isEqualTo(LocalTime.of(17, 0));
        assertThat(rules.minHoursBetweenHeavy()).isEqualTo(48);
        assertThat(rules.intensityMixWarning().minSessions()).isEqualTo(5);
        assertThat(rules.intensityMixWarning().maxDeviationPct()).isEqualTo(10);
        assertThat(rules.workoutTypes()).containsExactly("ENDURANCE", "SPEED", "TRIAL");
    }

    @Test
    void distanceWarningCarriesDetailsInTheSameOrderAsTheText() {
        TrainingSessionResponse r = sessionService.create(plan.getId(),
                new SaveTrainingSessionRequest(MONDAY, ShiftType.MORNING, 2400, null, Surface.TURF, SessionIntensity.LIGHT, null),
                auth(trainer));
        assertThat(r.warnings()).hasSize(1);
        assertThat(r.warningDetails()).hasSize(1);
        var d = r.warningDetails().get(0);
        assertThat(d.code()).isEqualTo("DISTANCE_OUT_OF_RANGE");
        assertThat(d.data()).containsEntry("distanceM", 2400).containsKeys("minDistanceM", "maxDistanceM");
        var ok = sessionService.create(plan.getId(),
                new SaveTrainingSessionRequest(MONDAY.plusDays(1), ShiftType.MORNING, 1200, null, Surface.TURF, SessionIntensity.LIGHT, null),
                auth(trainer));
        assertThat(ok.warnings()).isEmpty();
        assertThat(ok.warningDetails()).isEmpty();
    }

    // ---- C: xem trước người phụ trách -------------------------------------------------------------------

    @Test
    void previewFollowsTheSubstituteThenThePrimaryGroom() {
        var plain = sessionService.previewAssignee(horse.getId(), THURSDAY, auth(trainer));
        assertThat(plain.groom().id()).isEqualTo(groom.getId());
        assertThat(plain.substitute()).isFalse();
        assertThat(plain.primaryGroom().id()).isEqualTo(groom.getId());

        coverages.save(GroomCoverage.builder().horse(horse).primaryGroom(groom).substitute(otherGroom)
                .startDate(THURSDAY).endDate(THURSDAY).mode(CoverageMode.DAY).reason("Nghỉ").approvedBy(manager)
                .createdAt(java.time.LocalDateTime.now()).build());
        var covered = sessionService.previewAssignee(horse.getId(), THURSDAY, auth(trainer));
        assertThat(covered.groom().id()).isEqualTo(otherGroom.getId());
        assertThat(covered.substitute()).isTrue();
        assertThat(covered.primaryGroom().id()).isEqualTo(groom.getId());
        assertThat(sessionService.previewAssignee(horse.getId(), FRIDAY, auth(trainer)).substitute()).isFalse();
    }

    @Test
    void previewMatchesTheGroomOfTheSavedSession() {
        var preview = sessionService.previewAssignee(horse.getId(), THURSDAY, auth(trainer));
        var created = sessionService.create(plan.getId(),
                new SaveTrainingSessionRequest(THURSDAY, ShiftType.MORNING, 1200, null, Surface.TURF, SessionIntensity.LIGHT, null),
                auth(trainer));
        assertThat(created.groomId()).isEqualTo(preview.groom().id());
    }

    @Test
    void previewIsRefusedForUnknownHorsesAndOtherTrainers() {
        assertThatThrownBy(() -> sessionService.previewAssignee(999_999L, THURSDAY, auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> sessionService.previewAssignee(horse.getId(), THURSDAY, auth(otherTrainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(sessionService.previewAssignee(horse.getId(), THURSDAY, auth(manager)).groom()).isNotNull();
    }

    // ---- D: loại bài ------------------------------------------------------------------------------------

    @Test
    void workoutTypeIsStoredSeparatelyFromTheDescription() {
        var r = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(THURSDAY, ShiftType.MORNING, 1200,
                "6 vòng nhanh", Surface.TURF, SessionIntensity.LIGHT, null, WorkoutType.SPEED), auth(trainer));
        assertThat(r.workoutType()).isEqualTo(WorkoutType.SPEED);
        assertThat(r.volume()).isEqualTo("6 vòng nhanh");
        String full = "x".repeat(100);
        var longOne = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(FRIDAY, ShiftType.MORNING, 1200,
                full, Surface.TURF, SessionIntensity.LIGHT, null, WorkoutType.TRIAL), auth(trainer));
        assertThat(longOne.volume()).hasSize(100);
    }

    @Test
    void oldClientPrefixIsSplitButAnExplicitTypeWins() {
        var legacy = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(THURSDAY, ShiftType.MORNING, 1200,
                "ENDURANCE | 3 vòng", Surface.TURF, SessionIntensity.LIGHT, null), auth(trainer));
        assertThat(legacy.workoutType()).isEqualTo(WorkoutType.ENDURANCE);
        assertThat(legacy.volume()).isEqualTo("3 vòng");

        var plainText = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(FRIDAY, ShiftType.MORNING, 1200,
                "3 vòng", Surface.TURF, SessionIntensity.LIGHT, null), auth(trainer));
        assertThat(plainText.workoutType()).isNull();
        assertThat(plainText.volume()).isEqualTo("3 vòng");

        var explicit = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(SATURDAY, ShiftType.MORNING, 1200,
                "ENDURANCE | 3 vòng", Surface.TURF, SessionIntensity.LIGHT, null, WorkoutType.TRIAL), auth(trainer));
        assertThat(explicit.workoutType()).isEqualTo(WorkoutType.TRIAL);
        assertThat(explicit.volume()).isEqualTo("ENDURANCE | 3 vòng");
    }

    @Test
    void splitHandlesOddInputs() {
        assertThat(WorkoutType.split(null, "speed|4 vòng")).isEqualTo(new WorkoutType.Split(WorkoutType.SPEED, "4 vòng"));
        assertThat(WorkoutType.split(null, "TRIAL |")).isEqualTo(new WorkoutType.Split(WorkoutType.TRIAL, null));
        assertThat(WorkoutType.split(null, "SPRINT | x")).isEqualTo(new WorkoutType.Split(null, "SPRINT | x"));
        assertThat(WorkoutType.split(null, null)).isEqualTo(new WorkoutType.Split(null, null));
        assertThat(WorkoutType.split(null, "  ")).isEqualTo(new WorkoutType.Split(null, null));
    }

    // ---- giờ ca, cảnh báo hoàn thành, công bố -------------------------------------------------------------

    @Test
    void groomCannotStartAnAfternoonSessionAtTenButTheHeadTrainerCan() {
        TrainingSession s = session(plan, TODAY, LocalTime.of(13, 0), 1600, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        s.setShift(ShiftType.AFTERNOON);
        s.setGroom(groom);
        sessions.save(s);
        assertThatThrownBy(() -> sessionService.start(s.getId(), auth(groom))).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(api(e).getCode()).isEqualTo("SESSION_OUTSIDE_SHIFT");
        });
        assertThat(sessionService.start(s.getId(), auth(trainer)).status()).isEqualTo(SessionStatus.IN_PROGRESS);
    }

    @Test
    void groomCanStartInsideTheShiftWindow() {
        TrainingSession s = stored(SessionStatus.PLANNED);
        assertThat(sessionService.start(s.getId(), auth(groom)).status()).isEqualTo(SessionStatus.IN_PROGRESS);
    }

    @Test
    void rulesPublishTheStartWindowAndRunLimit() {
        var rules = catalog.current();
        assertThat(rules.startEarlyMinutes()).isEqualTo(30);
        assertThat(rules.maxRunsPerSession()).isEqualTo(3);
    }

    @Test
    void completingWithMoreRunsAndMoreDistanceThanPlannedOnlyWarns() {
        TrainingSession s = stored(SessionStatus.IN_PROGRESS);
        UUID run = simulations.start(s.getId(), auth(trainer)).runId();
        for (int i = 0; i < 4; i++) {
            runs.save(com.rtms.entity.TrainingSimulationRun.builder().session(s).runId(UUID.randomUUID()).writer(trainer)
                    .status(SimulationRunStatus.CLOSED).startedAt(java.time.LocalDateTime.now()).lastSavedElapsedMs(1000L).build());
        }
        saveDistance(s, run, 1000L, 2000);
        var done = sessionService.complete(s.getId(), auth(trainer), new CompleteSessionRequest(null, run, 2000));
        assertThat(done.status()).isEqualTo(SessionStatus.DONE);
        assertThat(done.warningDetails()).extracting(w -> w.code())
                .contains("RUNS_PER_SESSION_HIGH", "DISTANCE_OVER_PLAN");
    }
}
