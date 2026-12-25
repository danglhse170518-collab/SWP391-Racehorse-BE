package com.rtms.controller;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PUT /api/training-plans/{id}: quyền, lỗi 400/409 và dữ liệu kèm theo. */
class TrainingPlanUpdateControllerTest extends TrainingControllerTestBase {

    private Map<String, Object> body(TrainingPlan plan, int endOffset) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("name", "Giáo án riêng");
        b.put("goal", "Mới");
        b.put("endDate", TODAY.plusDays(endOffset).toString());
        b.put("sessionsPerWeek", 3);
        b.put("minDistanceM", 900);
        b.put("maxDistanceM", 1800);
        b.put("lightPct", 50);
        b.put("mediumPct", 30);
        b.put("heavyPct", 20);
        b.put("version", plan.getVersion());
        return b;
    }

    @Test
    void cannotEditWhileLocked() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        horse.setTrainingLocked(true);
        horses.saveAndFlush(horse);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), body(plan, 20)))
                .andExpect(status().isConflict());
    }

    @Test
    void trainerUpdatesAndGetsTheNewParameters() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), body(plan, 20)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Giáo án riêng"))
                .andExpect(jsonPath("$.sessionsPerWeek").value(3)).andExpect(jsonPath("$.customized").value(true))
                .andExpect(jsonPath("$.sessions").isArray());
    }

    @Test
    void basicHorsePlanCannotBeEditedBeyondThePackage() throws Exception {
        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.BASIC);
        horses.saveAndFlush(horse);
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        Map<String, Object> b = body(plan, 20); // heavyPct = 20
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Nhẹ hoặc Vừa")));

        b.put("lightPct", 70);
        b.put("mediumPct", 30);
        b.put("heavyPct", 0);
        b.put("sessionsPerWeek", 4);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("tối đa 3 buổi")));

        b.put("sessionsPerWeek", 3);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isOk());
    }

    @Test
    void otherRolesAreForbidden() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        for (var u : new com.rtms.entity.User[]{vet, manager, groom, owner, otherTrainer}) {
            mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(u)), body(plan, 20)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void invalidBodyIsRejectedWithFieldErrors() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        Map<String, Object> b = body(plan, 20);
        b.put("lightPct", 10);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").exists());
        b = body(plan, 20);
        b.remove("version");
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isBadRequest());
    }

    @Test
    void outOfRangeSessionsReturnCodeAndList() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        var s = session(plan, TODAY.plusDays(20), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), body(plan, 10)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_SESSIONS_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.details[0].sessionId").value(s.getId()))
                .andExpect(jsonPath("$.details[0].date").value(TODAY.plusDays(20).toString()))
                .andExpect(jsonPath("$.details[0].shift").exists()).andExpect(jsonPath("$.details[0].reason").exists());
    }

    @Test
    void staleVersionReturnsVersionConflictCode() throws Exception {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(28));
        Map<String, Object> b = body(plan, 20);
        b.put("version", plan.getVersion() + 7);
        mvc.perform(withBody(put("/api/training-plans/" + plan.getId()).with(as(trainer)), b))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_VERSION_CONFLICT"));
    }
}
