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
        session = session(plan, TODAY, LocalTime.of(7, 0), 1400, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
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
    void groomMustExplainAnIncompleteRunEvenWithoutBodyOrWithAnInflatedDistance() throws Exception {
        String run = start(groom);
        String complete = "/api/training-sessions/" + session.getId() + "/complete";
        mvc.perform(withBody(put(base).with(as(groom)), Map.of("runId", run, "points",
                        List.of(Map.of("elapsedMs", 1000, "payload", Map.of("distance", 5))))))
                .andExpect(status().isOk());
        mvc.perform(post(complete).with(as(groom))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLETION_NOTE_REQUIRED"));
        mvc.perform(withBody(post(complete).with(as(groom)), Map.of("runId", run, "savedDistanceM", 1400)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMPLETION_NOTE_REQUIRED"));
        mvc.perform(withBody(post(complete).with(as(groom)), Map.of("completionNote", "Dừng sớm")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));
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
        assertThat(after.getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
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

    // ---- flow2-replay-simulation-by-run-id ----

    private void expire(String runId) {
        TrainingSimulationRun r = runRepo.findByRunId(java.util.UUID.fromString(runId)).orElseThrow();
        r.setStatus(SimulationRunStatus.EXPIRED);
        r.setActiveSessionId(null);
        r.setClosedAt(java.time.LocalDateTime.now(com.rtms.config.ClockConfig.VIETNAM));
        runRepo.saveAndFlush(r);
    }

    /** A có điểm rồi hết hạn, B cùng buổi dữ liệu khác. */
    private String[] twoRuns() throws Exception {
        String a = start(groom);
        send(groom, a, 0L, 1, 1000L, 2).andExpect(status().isOk());
        expire(a);
        String b = start(groom);
        send(groom, b, 0L, 7, 500L, 8, 900L, 9).andExpect(status().isOk());
        return new String[]{a, b};
    }

    @Test
    void replayByRunIdReturnsExactRunWhileDefaultReturnsActive() throws Exception {
        String[] r = twoRuns();
        mvc.perform(get(base + "?runId=" + r[0]).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(r[0])).andExpect(jsonPath("$.status").value("EXPIRED"))
                .andExpect(jsonPath("$.hasData").value(true)).andExpect(jsonPath("$.sessionId").value(session.getId()))
                .andExpect(jsonPath("$.writerUserId").value(groom.getId()))
                .andExpect(jsonPath("$.lastSavedElapsedMs").value(1000))
                .andExpect(jsonPath("$.points.length()").value(2))
                .andExpect(jsonPath("$.points[0].payload.v").value(1)).andExpect(jsonPath("$.points[1].payload.v").value(2));
        mvc.perform(get(base + "?runId=" + r[1]).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(r[1])).andExpect(jsonPath("$.points.length()").value(3))
                .andExpect(jsonPath("$.points[0].elapsedMs").value(0)).andExpect(jsonPath("$.points[2].elapsedMs").value(900));
        mvc.perform(get(base).with(as(trainer))).andExpect(jsonPath("$.runId").value(r[1]));

        String horseUrl = "/api/horses/" + horse.getId() + "/training-simulations";
        mvc.perform(get(horseUrl).with(as(trainer))).andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void replayByRunIdStillWorksAfterSessionClosed() throws Exception {
        String[] r = twoRuns();
        session.setStatus(SessionStatus.DONE);
        sessions.saveAndFlush(session);
        mvc.perform(get(base + "?runId=" + r[0]).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(r[0])).andExpect(jsonPath("$.points.length()").value(2));
        mvc.perform(get(base + "?runId=" + r[1]).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(r[1])).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.points.length()").value(3));
    }

    @Test
    void replayByRunIdErrorsAndPermissions() throws Exception {
        String[] r = twoRuns();
        mvc.perform(get(base + "?runId=abc").with(as(trainer))).andExpect(status().isBadRequest());
        mvc.perform(get(base + "?runId=" + java.util.UUID.randomUUID()).with(as(trainer))).andExpect(status().isNotFound());
        mvc.perform(get(base + "?runId=" + r[0]).with(as(owner))).andExpect(status().isForbidden());
        mvc.perform(get(base + "?runId=" + r[0]).with(as(otherTrainer))).andExpect(status().isForbidden());
        mvc.perform(get(base + "?runId=" + java.util.UUID.randomUUID()).with(as(otherGroom))).andExpect(status().isForbidden());
        mvc.perform(get(base + "?runId=" + r[0])).andExpect(status().isUnauthorized());

        // lượt của buổi khác không được lộ qua buổi này
        TrainingSession other = session(session.getPlan(), TODAY.plusDays(1), LocalTime.of(7, 0), 1400,
                SessionIntensity.LIGHT, SessionStatus.PLANNED);
        other.setGroom(groom);
        other = sessions.save(other);
        mvc.perform(get("/api/training-sessions/" + other.getId() + "/simulation?runId=" + r[0]).with(as(trainer)))
                .andExpect(status().isNotFound());
    }

    @Test
    void replayByRunIdIsReadOnly() throws Exception {
        String a = start(groom);
        send(groom, a, 0L, 1).andExpect(status().isOk());
        expire(a);
        mvc.perform(get(base + "?runId=" + a).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED")).andExpect(jsonPath("$.writerUserId").value(groom.getId()));
        TrainingSimulationRun run = runRepo.findByRunId(java.util.UUID.fromString(a)).orElseThrow();
        assertThat(run.getStatus()).isEqualTo(SimulationRunStatus.EXPIRED);
        assertThat(run.getActiveSessionId()).isNull();
        assertThat(runRepo.findFirstBySession_IdAndActiveSessionIdIsNotNull(session.getId())).isEmpty();

        // lượt ACTIVE bỏ dở quá 2 phút hiển thị EXPIRED
        String b = start(groom);
        TrainingSimulationRun rb = runRepo.findByRunId(java.util.UUID.fromString(b)).orElseThrow();
        rb.setStartedAt(TODAY.atTime(10, 0).minusMinutes(5)); // Clock của test cố định 10:00 hôm nay
        runRepo.saveAndFlush(rb);
        mvc.perform(get(base + "?runId=" + b).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED")).andExpect(jsonPath("$.hasData").value(false))
                .andExpect(jsonPath("$.runId").value(b)).andExpect(jsonPath("$.points.length()").value(0));
    }

    @Test
    void expiredRunWithoutPointsCanBeContinuedOnlyWithoutReplacement() throws Exception {
        String a = start(groom);
        expire(a);
        send(groom, a, 0L, 1).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));

    }

    @Test
    void expiredRunCannotContinueOnceReplacementExists() throws Exception {
        String a = start(groom);
        expire(a);
        start(groom);
        send(groom, a, 0L, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SIMULATION_RUN_EXPIRED"));
    }

    @Test
    void openApiDocumentsOptionalRunIdParameter() throws Exception {
        mvc.perform(get("/v3/api-docs").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/training-sessions/{id}/simulation'].get.parameters[?(@.name=='runId')].required")
                        .value(false));
    }

    @Test
    void plannedSessionRejectsOpeningAndWritingBeforeItIsStarted() throws Exception {
        String run = start(groom);
        session.setStatus(SessionStatus.PLANNED);
        sessions.save(session);
        mvc.perform(post(base + "/runs").with(as(groom))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_STARTED"));
        send(groom, run, 0L, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_STARTED"));
        assertThat(runRepo.count()).isEqualTo(1);
    }
}
