package com.rtms.controller;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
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
        LocalDate today = LocalDate.now();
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
}
