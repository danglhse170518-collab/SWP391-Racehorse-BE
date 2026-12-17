package com.rtms.service;

import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.dto.request.UpdateTrainingPlanRequest;
import com.rtms.dto.response.TrainingPlanResponse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Nhóm 4 change flow2-fe-be-alignment: giáo án giữ bộ thông số riêng, sửa giáo án (PUT) và backfill. */
class TrainingPlanSnapshotTest extends TrainingTestBase {

    @Autowired TrainingPlanService planService;
    @Autowired TrainingPlanSnapshotBackfill backfill;
    @Autowired EntityManager em;

    private final LocalDate today = TODAY;

    private TrainingPlanResponse create(TrainingPhase phase) {
        return planService.create(new CreateTrainingPlanRequest(horse.getId(), template(phase).getId(), today,
                today.plusDays(28), "Mục tiêu"), auth(trainer));
    }

    private UpdateTrainingPlanRequest update(TrainingPlanResponse p, LocalDate end) {
        return new UpdateTrainingPlanRequest("Giáo án riêng", "Mục tiêu mới", end, 3, 900, 1800, 50, 30, 20, p.version());
    }

    private ApiException rejected(Runnable call) {
        return (ApiException) catchThrowable(call::run);
    }

    private static Throwable catchThrowable(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            return t;
        }
        throw new AssertionError("Expected an exception");
    }

    // ---- 4.1 snapshot ----------------------------------------------------------------------------------

    @Test
    void createCopiesTemplateParametersAndKeepsSource() {
        TrainingPlanTemplate t = template(TrainingPhase.BUILD);
        TrainingPlanResponse p = create(TrainingPhase.BUILD);
        assertThat(p.templateId()).isEqualTo(t.getId());
        assertThat(p.name()).isEqualTo(t.getName());
        assertThat(p.minAgeYears()).isEqualTo(t.getMinAgeYears());
        assertThat(p.sessionsPerWeek()).isEqualTo(t.getSessionsPerWeek());
        assertThat(p.minDistanceM()).isEqualTo(t.getMinDistanceM());
        assertThat(p.maxDistanceM()).isEqualTo(t.getMaxDistanceM());
        assertThat(p.lightPct()).isEqualTo(t.getLightPct());
        assertThat(p.mediumPct()).isEqualTo(t.getMediumPct());
        assertThat(p.heavyPct()).isEqualTo(t.getHeavyPct());
        assertThat(p.customized()).isFalse();
        assertThat(p.version()).isNotNull();
    }

    @Test
    void createRequestCanOverrideParameters() {
        TrainingPlanTemplate t = template(TrainingPhase.BUILD);
        var req = new CreateTrainingPlanRequest(horse.getId(), t.getId(), today, today.plusDays(28), null,
                "Riêng của Sấm Chớp", null, 2, 1000, 2000, 60, 30, 10);
        TrainingPlanResponse p = planService.create(req, auth(trainer));
        assertThat(p.name()).isEqualTo("Riêng của Sấm Chớp");
        assertThat(p.sessionsPerWeek()).isEqualTo(2);
        assertThat(p.minDistanceM()).isEqualTo(1000);
        assertThat(p.lightPct()).isEqualTo(60);
        assertThat(p.minAgeYears()).isEqualTo(t.getMinAgeYears());
        assertThat(p.customized()).isTrue();
    }

    @Test
    void createRejectsInconsistentOverrides() {
        TrainingPlanTemplate t = template(TrainingPhase.BUILD);
        var badSum = new CreateTrainingPlanRequest(horse.getId(), t.getId(), today, today.plusDays(28), null,
                null, null, null, null, null, 50, 30, 30);
        assertThatThrownBy(() -> planService.create(badSum, auth(trainer))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        var badRange = new CreateTrainingPlanRequest(horse.getId(), t.getId(), today, today.plusDays(28), null,
                null, null, null, 3000, 2000, null, null, null);
        assertThatThrownBy(() -> planService.create(badRange, auth(trainer))).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void editingTheTemplateDoesNotChangeAppliedPlans() {
        TrainingPlanResponse p = create(TrainingPhase.BUILD);
        TrainingPlanTemplate t = template(TrainingPhase.BUILD);
        t.setName("Tăng tải (đã sửa)");
        t.setMaxDistanceM(4999);
        t.setSessionsPerWeek(1);
        templates.saveAndFlush(t);
        em.clear();

        TrainingPlanResponse detail = planService.get(p.id(), auth(trainer));
        assertThat(detail.name()).isEqualTo(p.name()).isNotEqualTo("Tăng tải (đã sửa)");
        assertThat(detail.maxDistanceM()).isEqualTo(p.maxDistanceM()).isNotEqualTo(4999);
        assertThat(detail.sessionsPerWeek()).isEqualTo(p.sessionsPerWeek());
    }

    @Test
    void listAndDetailReturnTheParameters() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        var listed = planService.list(horse.getId(), null, null, null, 0, 10, auth(trainer)).items().get(0);
        assertThat(listed.name()).isEqualTo(p.name());
        assertThat(listed.minDistanceM()).isEqualTo(p.minDistanceM());
        assertThat(listed.sessions()).isEmpty();
        TrainingPlanResponse detail = planService.get(p.id(), auth(trainer));
        assertThat(detail.sessionsPerWeek()).isEqualTo(p.sessionsPerWeek());
        assertThat(detail.sessions()).isNotNull();
    }

    @Test
    void backfillFillsLegacyPlansOnceAndNeverOverwrites() {
        TrainingPlan legacy = plans.saveAndFlush(TrainingPlan.builder().horse(horse).trainer(trainer)
                .template(template(TrainingPhase.PEAK)).phase(TrainingPhase.PEAK).startDate(today)
                .endDate(today.plusDays(20)).status(PlanStatus.ACTIVE).build());
        assertThat(legacy.getName()).isNull();

        assertThat(backfill.backfill()).isGreaterThanOrEqualTo(1);
        assertThat(legacy.getName()).isEqualTo(template(TrainingPhase.PEAK).getName());
        assertThat(legacy.getMaxDistanceM()).isEqualTo(template(TrainingPhase.PEAK).getMaxDistanceM());

        legacy.setMaxDistanceM(2222);
        plans.saveAndFlush(legacy);
        assertThat(backfill.backfill()).isZero();
        assertThat(legacy.getMaxDistanceM()).isEqualTo(2222);
    }

    // ---- 4.3 PUT ---------------------------------------------------------------------------------------

    @Test
    void trainerUpdatesParametersAndMarksCustomized() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        TrainingPlanResponse u = planService.update(p.id(), update(p, today.plusDays(20)), auth(trainer));
        assertThat(u.name()).isEqualTo("Giáo án riêng");
        assertThat(u.goal()).isEqualTo("Mục tiêu mới");
        assertThat(u.endDate()).isEqualTo(today.plusDays(20));
        assertThat(u.sessionsPerWeek()).isEqualTo(3);
        assertThat(u.minDistanceM()).isEqualTo(900);
        assertThat(u.heavyPct()).isEqualTo(20);
        assertThat(u.customized()).isTrue();
        assertThat(u.version()).isGreaterThan(p.version());
        // các trường không đổi
        assertThat(u.startDate()).isEqualTo(today);
        assertThat(u.phase()).isEqualTo(TrainingPhase.BASE);
        assertThat(u.templateId()).isEqualTo(p.templateId());
        assertThat(u.horseId()).isEqualTo(p.horseId());
    }

    @Test
    void onlyTheResponsibleTrainerMayUpdate() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        assertThat(statusOf(rejected(() -> planService.update(p.id(), update(p, today.plusDays(20)), auth(otherTrainer)))))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void closedPlanCannotBeUpdated() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        planService.close(p.id(), auth(trainer));
        var current = planService.get(p.id(), auth(trainer));
        ApiException e = rejected(() -> planService.update(p.id(), update(current, today.plusDays(20)), auth(trainer)));
        assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void planPastItsEndDateCannotBeUpdated() {
        TrainingPlan old = plans.saveAndFlush(TrainingPlan.builder().horse(horse).trainer(trainer)
                .template(template(TrainingPhase.BASE)).phase(TrainingPhase.BASE).startDate(today.minusDays(30))
                .endDate(today.minusDays(1)).status(PlanStatus.ACTIVE).build());
        var req = new UpdateTrainingPlanRequest("x", null, today.plusDays(5), 3, 900, 1800, 50, 30, 20, old.getVersion());
        assertThat(statusOf(rejected(() -> planService.update(old.getId(), req, auth(trainer))))).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void planMustStaySevenDaysInclusive() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        assertThat(statusOf(rejected(() -> planService.update(p.id(), update(p, today.plusDays(5)), auth(trainer)))))
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(planService.update(p.id(), update(p, today.plusDays(6)), auth(trainer)).endDate()).isEqualTo(today.plusDays(6));
    }

    @Test
    void extendingIntoAnotherPlanOfTheHorseConflicts() {
        TrainingPlanResponse p = planService.create(new CreateTrainingPlanRequest(horse.getId(), template(TrainingPhase.BASE).getId(),
                today, today.plusDays(10), null), auth(trainer));
        plans.saveAndFlush(TrainingPlan.builder().horse(horse).trainer(trainer).template(template(TrainingPhase.BUILD))
                .phase(TrainingPhase.BUILD).startDate(today.plusDays(20)).endDate(today.plusDays(40))
                .status(PlanStatus.ACTIVE).build());
        assertThat(statusOf(rejected(() -> planService.update(p.id(), update(p, today.plusDays(25)), auth(trainer)))))
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(planService.update(p.id(), update(p, today.plusDays(15)), auth(trainer)).endDate()).isEqualTo(today.plusDays(15));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shorteningBelowExistingSessionsConflictsWithListAndSavesNothing() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        TrainingPlan plan = plans.findById(p.id()).orElseThrow();
        TrainingSession late = session(plan, today.plusDays(20), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession canceled = session(plan, today.plusDays(22), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.CANCELED);
        TrainingSession inside = session(plan, today.plusDays(8), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        ApiException e = rejected(() -> planService.update(p.id(), update(p, today.plusDays(10)), auth(trainer)));
        assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("PLAN_SESSIONS_OUT_OF_RANGE");
        List<Map<String, Object>> list = (List<Map<String, Object>>) e.getDetails();
        assertThat(list).hasSize(1);
        assertThat(list.get(0)).containsEntry("sessionId", late.getId()).containsEntry("date", late.getSessionDate())
                .containsKeys("shift", "reason");
        em.clear();
        TrainingPlan after = plans.findById(p.id()).orElseThrow();
        assertThat(after.getEndDate()).isEqualTo(today.plusDays(28));
        assertThat(after.getName()).isNotEqualTo("Giáo án riêng");
        assertThat(canceled.getId()).isNotNull();
        assertThat(inside.getId()).isNotNull();
    }

    @Test
    void parameterDriftOnlySavesAndLeavesSessionsAlone() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        TrainingPlan plan = plans.findById(p.id()).orElseThrow();
        TrainingSession s = session(plan, today.plusDays(8), LocalTime.of(6, 0), 5000, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        planService.update(p.id(), update(p, today.plusDays(28)), auth(trainer));
        em.flush();
        em.clear();
        TrainingSession reloaded = sessions.findById(s.getId()).orElseThrow();
        assertThat(reloaded.getDistanceM()).isEqualTo(5000);
        assertThat(reloaded.getStatus()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void staleVersionConflicts() {
        TrainingPlanResponse p = create(TrainingPhase.BASE);
        planService.update(p.id(), update(p, today.plusDays(20)), auth(trainer));
        ApiException e = rejected(() -> planService.update(p.id(), update(p, today.plusDays(21)), auth(trainer)));
        assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("PLAN_VERSION_CONFLICT");
    }
}
