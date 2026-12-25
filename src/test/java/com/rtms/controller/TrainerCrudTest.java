package com.rtms.controller;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.DietPlanRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TrainerCrudTest extends TrainingControllerTestBase {
    @Autowired DietPlanRepository diets;

    @Test
    void deleteUnusedTemplate() throws Exception {
        var t = templates.save(TrainingPlanTemplate.builder().name("Test CRUD").createdBy(trainer).build());
        mvc.perform(delete("/api/training-templates/{id}", t.getId()).with(as(trainer))).andExpect(status().isNoContent());
        assertThat(templates.existsById(t.getId())).isFalse();
    }

    @Test
    void deleteFutureSessionThenEmptyPlan() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, THURSDAY, THURSDAY.plusWeeks(2));
        var s = session(p, THURSDAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(delete("/api/training-sessions/{id}", s.getId()).with(as(trainer))).andExpect(status().isNoContent());
        mvc.perform(delete("/api/training-plans/{id}", p.getId()).with(as(trainer))).andExpect(status().isNoContent());
        assertThat(plans.existsById(p.getId())).isFalse();
    }

    @Test
    void protectHistory() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.DONE);
        mvc.perform(delete("/api/training-sessions/{id}", s.getId()).with(as(trainer))).andExpect(status().isConflict());
        mvc.perform(delete("/api/training-plans/{id}", p.getId()).with(as(trainer))).andExpect(status().isConflict());
        mvc.perform(delete("/api/training-plans/{id}", p.getId()).with(as(otherTrainer))).andExpect(status().isForbidden());
    }

    @Test
    void deleteProposedDietOnly() throws Exception {
        var d = diets.save(DietPlan.builder().horse(horse).proposedBy(trainer).status(DietPlanStatus.PROPOSED).build());
        mvc.perform(delete("/api/diet-plans/{id}", d.getId()).with(as(trainer))).andExpect(status().isNoContent());
        assertThat(diets.existsById(d.getId())).isFalse();
    }

    @Test
    void protectDefaultTemplatesAndApprovedDiets() throws Exception {
        var t = template(TrainingPhase.BASE);
        mvc.perform(delete("/api/training-templates/{id}", t.getId()).with(as(trainer))).andExpect(status().isForbidden());
        var d = diets.save(DietPlan.builder().horse(horse).proposedBy(trainer).status(DietPlanStatus.ACTIVE).build());
        mvc.perform(delete("/api/diet-plans/{id}", d.getId()).with(as(trainer))).andExpect(status().isConflict());
        mvc.perform(delete("/api/diet-plans/{id}", d.getId()).with(as(otherTrainer))).andExpect(status().isForbidden());
    }

    @Test
    void rejectWrongTrainerAndStartedShift() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(delete("/api/training-sessions/{id}", s.getId()).with(as(otherTrainer))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/training-sessions/{id}", s.getId()).with(as(trainer))).andExpect(status().isConflict());
        mvc.perform(delete("/api/training-sessions/{id}", s.getId()).with(as(groom))).andExpect(status().isForbidden());
    }

    @Test
    void protectAutomaticAlertsAndValidateReadings() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.DONE);
        var v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(90)
                .temperatureC(new BigDecimal("38.5")).build());
        var alert = alerts.save(ThresholdAlert.builder().horse(horse).vitalSign(v).metric(AlertMetric.HEART_RATE)
                .value(BigDecimal.valueOf(90)).threshold(BigDecimal.valueOf(80)).build());
        mvc.perform(delete("/api/threshold-alerts/{id}", alert.getId()).with(as(trainer))).andExpect(status().isForbidden());
        mvc.perform(withBody(post("/api/threshold-alerts").with(as(trainer)),
                Map.of("vitalSignId", v.getId(), "metric", "HEART_RATE", "threshold", 85))).andExpect(status().isConflict());
        var invalid = Map.of("vitalSignId", v.getId(), "metric", "TEMPERATURE", "threshold", 39);
        mvc.perform(withBody(post("/api/threshold-alerts").with(as(trainer)), invalid)).andExpect(status().isBadRequest());
        mvc.perform(withBody(post("/api/threshold-alerts").with(as(otherTrainer)), invalid)).andExpect(status().isForbidden());
    }

    @Test
    void manualAlertUsesMeasuredValue() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.DONE);
        var v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(90)
                .temperatureC(new BigDecimal("38.5")).build());
        mvc.perform(get("/api/threshold-alerts/readings").param("horseId", horse.getId().toString()).with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(v.getId()));
        var body = Map.of("vitalSignId", v.getId(), "metric", "HEART_RATE", "threshold", 80);
        var result = mvc.perform(withBody(post("/api/threshold-alerts").with(as(trainer)), body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.value").value(90)).andReturn();
        long id = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(withBody(put("/api/threshold-alerts/{id}", id).with(as(trainer)), Map.of("threshold", 85)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.threshold").value(85));
        mvc.perform(delete("/api/threshold-alerts/{id}", id).with(as(trainer))).andExpect(status().isNoContent());
        assertThat(alerts.existsById(id)).isFalse();
        assertThat(vitalSigns.existsById(v.getId())).isTrue();
    }
}
