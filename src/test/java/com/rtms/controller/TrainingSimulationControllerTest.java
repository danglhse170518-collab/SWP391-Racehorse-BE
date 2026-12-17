package com.rtms.controller;

import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** flow2-fe-be-alignment nhóm 6: lưu và phát lại mô phỏng buổi tập. */
class TrainingSimulationControllerTest extends TrainingControllerTestBase {

    @Autowired com.rtms.repository.TrainingSimulationRunRepository runRepo;
    @Autowired com.rtms.repository.TrainingSimulationPointRepository pointRepo;

    private TrainingSession session;
    private String base;

    @BeforeEach
    void setUp() {
        TrainingPlan plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(20));
        session = session(plan, TODAY, LocalTime.of(7, 0), 1400, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session.setGroom(groom);
        session = sessions.save(session);
        base = "/api/training-sessions/" + session.getId() + "/simulation";
    }

    private String start(User u) throws Exception {
        String body = mvc.perform(post(base + "/runs").with(as(u))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("runId").asText();
    }

    private ResultActions send(User u, String runId, Object... pairs) throws Exception {
        List<Map<String, Object>> pts = new java.util.ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            pts.add(Map.of("elapsedMs", pairs[i], "payload", Map.of("v", pairs[i + 1])));
        }
        return mvc.perform(withBody(put(base).with(as(u)), Map.of("runId", runId, "points", pts)));
    }

    @Test
    void retryingSameBatchDoesNotDuplicateAndKeepsOldPoints() throws Exception {
        String run = start(groom);
        send(groom, run, 0L, 1, 1000L, 2).andExpect(status().isOk()).andExpect(jsonPath("$.lastSavedElapsedMs").value(1000));
        send(groom, run, 0L, 1, 1000L, 2).andExpect(status().isOk()).andExpect(jsonPath("$.lastSavedElapsedMs").value(1000));
        send(groom, run, 2000L, 3).andExpect(status().isOk()).andExpect(jsonPath("$.lastSavedElapsedMs").value(2000));
        // lô cũ gửi muộn không kéo lastSavedElapsedMs lùi và ghi đè theo khóa
        send(groom, run, 1000L, 9).andExpect(jsonPath("$.lastSavedElapsedMs").value(2000));

        mvc.perform(get(base).with(as(groom))).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasData").value(true))
                .andExpect(jsonPath("$.points.length()").value(3))
                .andExpect(jsonPath("$.points[1].payload.v").value(9))
                .andExpect(jsonPath("$.lastSavedElapsedMs").value(2000))
                .andExpect(jsonPath("$.runId").value(run));
        assertThat(pointRepo.count()).isEqualTo(3);
    }

    @Test
    void secondRunWhileActiveIsRejectedForSameOrOtherUser() throws Exception {
        start(groom);
        mvc.perform(post(base + "/runs").with(as(groom))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SIMULATION_RUN_ACTIVE"));
        mvc.perform(post(base + "/runs").with(as(trainer))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SIMULATION_RUN_ACTIVE"));
    }

    @Test
    void otherWriterCannotWriteToSomeoneElsesRun() throws Exception {
        String run = start(groom);
        send(trainer, run, 0L, 1).andExpect(status().isForbidden());
    }

    @Test
    void abandonedRunExpiresAfterTwoMinutesWithoutBatch() throws Exception {
        start(groom);
        TrainingSimulationRun r = runRepo.findAll().get(0);
        r.setStartedAt(java.time.LocalDateTime.now(java.time.Clock.fixed(TODAY.atTime(10, 0)
                .atZone(com.rtms.config.ClockConfig.VIETNAM).toInstant(), com.rtms.config.ClockConfig.VIETNAM)).minusMinutes(3));
        runRepo.saveAndFlush(r);
        mvc.perform(post(base + "/runs").with(as(trainer))).andExpect(status().isCreated());
        assertThat(runRepo.findById(r.getId()).orElseThrow().getStatus()).isEqualTo(SimulationRunStatus.EXPIRED);
    }

    @Test
    void writePermissionsByRole() throws Exception {
        mvc.perform(post(base + "/runs").with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(post(base + "/runs").with(as(vet))).andExpect(status().isForbidden());
        mvc.perform(post(base + "/runs").with(as(manager))).andExpect(status().isForbidden());
        mvc.perform(post(base + "/runs").with(as(otherGroom))).andExpect(status().isForbidden());
        mvc.perform(post(base + "/runs").with(as(otherTrainer))).andExpect(status().isForbidden());
        String run = start(trainer);
        send(owner, run, 0L, 1).andExpect(status().isForbidden());
        send(vet, run, 0L, 1).andExpect(status().isForbidden());
        send(otherGroom, run, 0L, 1).andExpect(status().isForbidden());
        send(trainer, run, 0L, 1).andExpect(status().isOk());
    }

    @Test
    void readPermissionsByRole() throws Exception {
        String run = start(groom);
        send(groom, run, 0L, 1).andExpect(status().isOk());
        for (User u : List.of(trainer, manager, vet, groom)) {
            mvc.perform(get(base).with(as(u))).andExpect(status().isOk()).andExpect(jsonPath("$.hasData").value(true));
        }
        mvc.perform(get(base).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(get(base).with(as(otherGroom))).andExpect(status().isForbidden());
        mvc.perform(get(base).with(as(otherTrainer))).andExpect(status().isForbidden());

        String horseUrl = "/api/horses/" + horse.getId() + "/training-simulations";
        for (User u : List.of(trainer, manager, vet)) {
            mvc.perform(get(horseUrl).with(as(u))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].sessionId").value(session.getId()));
        }
        mvc.perform(get(horseUrl).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(get(horseUrl).with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(get(horseUrl).with(as(otherTrainer))).andExpect(status().isForbidden());
        mvc.perform(get(horseUrl + "?from=" + TODAY.plusDays(1)).with(as(trainer)))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void sessionWithoutSimulationReturnsClearEmptyAnswer() throws Exception {
        mvc.perform(get(base).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasData").value(false))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.points.length()").value(0));
    }

    @Test
    void simulationDoesNotChangeSessionOrVitals() throws Exception {
        long vitalsBefore = vitalSigns.count();
        long alertsBefore = alerts.count();
        String run = start(groom);
        send(groom, run, 0L, 1, 500L, 2).andExpect(status().isOk());
        mvc.perform(get(base).with(as(trainer))).andExpect(status().isOk());
        TrainingSession after = sessions.findById(session.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(after.getCompletedAt()).isNull();
        assertThat(vitalSigns.count()).isEqualTo(vitalsBefore);
        assertThat(alerts.count()).isEqualTo(alertsBefore);
    }

    @Test
    void finishedSessionRejectsNewRunAndClosesActiveRunOnRead() throws Exception {
        String run = start(groom);
        session.setStatus(SessionStatus.DONE);
        sessions.saveAndFlush(session);
        send(groom, run, 0L, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SIMULATION_SESSION_CLOSED"));
        mvc.perform(get(base).with(as(groom))).andExpect(status().isOk());
        assertThat(runRepo.findAll().get(0).getStatus()).isEqualTo(SimulationRunStatus.CLOSED);
        mvc.perform(post(base + "/runs").with(as(groom))).andExpect(status().isConflict());
    }
}
