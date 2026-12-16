package com.rtms.controller;

import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API tổng quan huấn luyện và thể trạng ngựa: quyền theo vai trò và hình dạng phản hồi. */
class TrainingDashboardControllerTest extends TrainingControllerTestBase {

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/training/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId())).andExpect(status().isUnauthorized());
    }

    @Test
    void dashboardIsForTrainerVetAndManagerOnly() throws Exception {
        mvc.perform(get("/api/training/dashboard").with(as(trainer))).andExpect(status().isOk());
        mvc.perform(get("/api/training/dashboard").with(as(vet))).andExpect(status().isOk());
        mvc.perform(get("/api/training/dashboard").with(as(manager))).andExpect(status().isOk());
        mvc.perform(get("/api/training/dashboard").with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(get("/api/training/dashboard").with(as(owner))).andExpect(status().isForbidden());
    }

    @Test
    void dashboardShapeIncludesTodaySessions() throws Exception {
        LocalDate today = TODAY;
        TrainingPlan plan = plan(horse, TrainingPhase.BUILD, today.minusDays(3), today.plusDays(30));
        session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        mvc.perform(get("/api/training/dashboard").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.todaySessions.length()").value(1))
                .andExpect(jsonPath("$.openAlertCount").value(0))
                .andExpect(jsonPath("$.openAlerts.length()").value(0))
                .andExpect(jsonPath("$.restrictedHorses.length()").value(0));
    }

    @Test
    void fitnessRespectsHorseVisibility() throws Exception {
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.horseCode").value("HF2001"))
                .andExpect(jsonPath("$.recentSessions.length()").value(0));
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(groom))).andExpect(status().isOk());
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(otherGroom))).andExpect(status().isForbidden());
        mvc.perform(get("/api/horses/{id}/fitness", 999999L).with(as(trainer))).andExpect(status().isNotFound());
    }

    // ---- chủ ngựa chỉ thấy buổi đã được HLV đánh giá (change owner-fitness-evaluated-only) ----------

    private TrainingSession a, b;

    private void scenarioAB() {
        horse.setWeightKg(new BigDecimal("480.0"));
        horse.setAdmittedAt(TODAY.minusMonths(6));
        horses.save(horse);
        TrainingPlan plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(30), TODAY.plusDays(30));
        a = session(plan, TODAY.minusDays(2), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        vitalSigns.save(VitalSign.builder().session(a).recordedBy(vet).heartRateBpm(88)
                .temperatureC(new BigDecimal("38.2")).weightKg(new BigDecimal("491.7")).build());
        b = session(plan, TODAY.minusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        VitalSign vb = vitalSigns.save(VitalSign.builder().session(b).recordedBy(vet).heartRateBpm(224)
                .temperatureC(new BigDecimal("40.3")).weightKg(new BigDecimal("502.4")).build());
        for (int i = 0; i < 2; i++) {
            alerts.save(ThresholdAlert.builder().vitalSign(vb).horse(horse).metric(AlertMetric.HEART_RATE)
                    .value(new BigDecimal("224.0")).threshold(new BigDecimal("220.0")).build());
        }
    }

    private void evaluate(TrainingSession s, int rating) {
        s.setRating(rating);
        s.setEvaluatedAt(LocalDateTime.now());
        sessions.save(s);
    }

    @Test
    void ownerFitnessAtThreeMilestones() throws Exception {
        scenarioAB();
        var fitness = get("/api/horses/{id}/fitness", horse.getId());

        mvc.perform(fitness.with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.recentSessions.length()").value(0))
                .andExpect(jsonPath("$.openAlertCount").value(0))
                .andExpect(jsonPath("$.currentWeightKg").value(480.0))
                .andExpect(jsonPath("$.currentWeightSource").value("ADMISSION"))
                .andExpect(jsonPath("$.weightHistory.length()").value(1))
                .andExpect(jsonPath("$.weightChangeKg").doesNotExist())
                .andExpect(jsonPath("$.weightChangePct").doesNotExist());

        evaluate(a, 4);
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.recentSessions.length()").value(1))
                .andExpect(jsonPath("$.recentSessions[0].sessionId").value(a.getId()))
                .andExpect(jsonPath("$.recentSessions[0].heartRateBpm").value(88))
                .andExpect(jsonPath("$.openAlertCount").value(0))
                .andExpect(jsonPath("$.currentWeightKg").value(491.7))
                .andExpect(jsonPath("$.currentWeightSource").value("VITAL_SIGN"))
                .andExpect(jsonPath("$.weightHistory.length()").value(1))
                .andExpect(jsonPath("$.weightChangeKg").doesNotExist())
                .andExpect(jsonPath("$.weightChangePct").doesNotExist());

        evaluate(b, 3);
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.recentSessions.length()").value(2))
                .andExpect(jsonPath("$.recentSessions[0].sessionId").value(b.getId()))
                .andExpect(jsonPath("$.recentSessions[1].sessionId").value(a.getId()))
                .andExpect(jsonPath("$.openAlertCount").value(2))
                .andExpect(jsonPath("$.currentWeightKg").value(502.4))
                .andExpect(jsonPath("$.weightHistory.length()").value(2))
                .andExpect(jsonPath("$.weightChangeKg").value(10.7))
                .andExpect(jsonPath("$.weightChangePct").value(2.2));
    }

    @Test
    void staffSeePendingSessionsUnchanged() throws Exception {
        scenarioAB();
        for (User u : new User[]{trainer, vet, manager, groom}) {
            mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(u))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.recentSessions.length()").value(2))
                    .andExpect(jsonPath("$.openAlertCount").value(2))
                    .andExpect(jsonPath("$.currentWeightKg").value(502.4))
                    .andExpect(jsonPath("$.weightChangeKg").value(10.7));
        }
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(otherGroom))).andExpect(status().isForbidden());
    }

    @Test
    void anotherOwnerIsForbiddenAndAnonymousIsUnauthorized() throws Exception {
        scenarioAB();
        evaluate(a, 4);
        User stranger = user("owner-other@flow2.test", RoleCode.HORSE_OWNER);
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId()).with(as(stranger))).andExpect(status().isForbidden());
        mvc.perform(get("/api/horses/{id}/fitness", horse.getId())).andExpect(status().isUnauthorized());
    }
}
