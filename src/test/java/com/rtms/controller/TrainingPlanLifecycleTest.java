package com.rtms.controller;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TrainingPlanLifecycleTest extends TrainingControllerTestBase {
    private static final String PLAN = "/api/training-plans/{id}";

    private TrainingPlan closed() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(13));
        mvc.perform(put(PLAN + "/close", p.getId()).with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        return p;
    }

    private Map<String, Object> dates(int start, int end, long version) {
        return Map.of("startDate", TODAY.plusDays(start), "endDate", TODAY.plusDays(end), "version", version);
    }

    @Test
    void reopenSamePlanKeepsHistoryAndNeverReactivatesOldSessions() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY.minusWeeks(1), TODAY.plusDays(13));
        var done = session(p, TODAY.minusDays(1), LocalTime.NOON, 800, SessionIntensity.LIGHT, SessionStatus.DONE);
        var pending = session(p, TODAY, LocalTime.NOON, 800, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        var future = session(p, TODAY.plusDays(2), LocalTime.NOON, 800, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(put(PLAN + "/close", p.getId()).with(as(trainer))).andExpect(status().isOk());
        mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(trainer)), dates(1, 7, p.getVersion())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(p.getId()))
                .andExpect(jsonPath("$.closedAt").isEmpty()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startDate").value(TODAY.plusDays(1).toString()))
                .andExpect(jsonPath("$.endDate").value(TODAY.plusDays(7).toString()))
                .andExpect(jsonPath("$.sessions.length()").value(3));
        assertThat(done.getStatus()).isEqualTo(SessionStatus.DONE);
        assertThat(pending.getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(future.getStatus()).isEqualTo(SessionStatus.CANCELED);
        mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(trainer)), dates(3, 9, p.getVersion())))
                .andExpect(status().isConflict());
    }

    @Test
    void restoreRequiresNewDatesAndCurrentVersion() throws Exception {
        var p = closed();
        var action = PLAN + "/restore";
        mvc.perform(withBody(put(action, p.getId()).with(as(trainer)), Map.of())).andExpect(status().isBadRequest());
        for (var body : java.util.List.of(dates(-1, 7, 1), dates(1, 6, 1), dates(5, 3, 1), dates(0, 13, 1))) {
            mvc.perform(withBody(put(action, p.getId()).with(as(trainer)), body)).andExpect(status().isBadRequest());
        }
        mvc.perform(withBody(put(action, p.getId()).with(as(trainer)), dates(1, 7, 0)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_VERSION_CONFLICT"));
        plan(horse, TrainingPhase.BASE, TODAY.plusDays(7), TODAY.plusDays(20));
        mvc.perform(withBody(put(action, p.getId()).with(as(trainer)), dates(1, 7, 1))).andExpect(status().isConflict());
        assertThat(p.getStatus()).isEqualTo(PlanStatus.CLOSED);
    }

    @Test
    void onlyResponsibleTrainerCanRestoreAndTrainingLockIsRespected() throws Exception {
        var p = closed();
        for (var actor : java.util.List.of(otherTrainer, manager, groom, owner)) {
            mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(actor)), dates(0, 6, 1)))
                    .andExpect(status().isForbidden());
            mvc.perform(delete(PLAN, p.getId()).with(as(actor))).andExpect(status().isForbidden());
        }
        horse.setTrainingLocked(true);
        mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(trainer)), dates(0, 6, 1)))
                .andExpect(status().isBadRequest());
        assertThat(p.getStatus()).isEqualTo(PlanStatus.CLOSED);
    }

    @Test
    void deleteClosedPlanDoesNotEraseSessionHistoryOrLeaveVisiblePlan() throws Exception {
        var p = closed();
        var old = session(p, TODAY, LocalTime.NOON, 800, SessionIntensity.LIGHT, SessionStatus.DONE);
        mvc.perform(delete(PLAN, p.getId()).with(as(trainer))).andExpect(status().isNoContent());
        mvc.perform(get(PLAN, p.getId()).with(as(trainer))).andExpect(status().isNotFound());
        mvc.perform(get("/api/training-plans").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/training-sessions/{id}", old.getId()).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
        mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(trainer)), dates(1, 7, 1)))
                .andExpect(status().isNotFound());
    }

    @Test
    void closedPlanWithoutSessionsCanBeDeleted() throws Exception {
        var p = closed();
        mvc.perform(delete(PLAN, p.getId()).with(as(trainer))).andExpect(status().isNoContent());
        assertThat(plans.existsById(p.getId())).isFalse();
    }

    @Test
    void inProgressSessionPreventsDeleteAndRestore() throws Exception {
        var p = closed();
        session(p, TODAY, LocalTime.NOON, 800, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        mvc.perform(delete(PLAN, p.getId()).with(as(trainer))).andExpect(status().isConflict());
        mvc.perform(withBody(put(PLAN + "/restore", p.getId()).with(as(trainer)), dates(1, 7, 1)))
                .andExpect(status().isConflict());
    }
}
