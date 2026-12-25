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
    void trainerCannotWriteEvenLegacyManualAlerts() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.DONE);
        var v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(90)
                .temperatureC(new BigDecimal("38.5")).build());
        var alert = alerts.save(ThresholdAlert.builder().horse(horse).vitalSign(v).metric(AlertMetric.HEART_RATE)
                .value(BigDecimal.valueOf(90)).threshold(BigDecimal.valueOf(80)).createdBy(trainer.getId()).build());
        mvc.perform(delete("/api/threshold-alerts/{id}", alert.getId()).with(as(trainer))).andExpect(status().isForbidden());
        mvc.perform(withBody(post("/api/threshold-alerts").with(as(trainer)),
                Map.of("vitalSignId", v.getId(), "metric", "TEMPERATURE", "threshold", 38))).andExpect(status().isForbidden());
        mvc.perform(withBody(put("/api/threshold-alerts/{id}", alert.getId()).with(as(trainer)),
                Map.of("threshold", 85))).andExpect(status().isForbidden());
        mvc.perform(get("/api/threshold-alerts").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        assertThat(alerts.existsById(alert.getId())).isTrue();
    }

    @Test
    void trainerReadsNormalResultsOnlyForAssignedHorses() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, LocalTime.of(7, 0), 500, SessionIntensity.LIGHT, SessionStatus.DONE);
        var v = vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(90)
                .temperatureC(new BigDecimal("38.5")).build());
        String path = "/api/training-sessions/vital-signs";
        mvc.perform(get(path).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(v.getId()))
                .andExpect(jsonPath("$.items[0].recordedByName").value(vet.getFullName()))
                .andExpect(jsonPath("$.items[0].heartRateBpm").value(90))
                .andExpect(jsonPath("$.items[0].alerts").isEmpty());
        mvc.perform(get(path).param("alertsOnly", "true").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(path).param("horseId", horse.getId().toString()).with(as(otherTrainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(path).with(as(groom))).andExpect(status().isForbidden());
    }
}
