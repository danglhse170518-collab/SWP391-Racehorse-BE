package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.User;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API buổi tập, chỉ số sinh tồn và cảnh báo: quyền theo vai trò, lỗi 400/403/409 và một đường đi trọn vẹn. */
class TrainingSessionControllerTest extends TrainingControllerTestBase {

    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(30));
    }

    private Map<String, Object> sessionBody(LocalDate date, int distance, String intensity) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionDate", date.toString());
        body.put("shift", "MORNING");
        body.put("distanceM", distance);
        body.put("surface", "TURF");
        body.put("intensity", intensity);
        body.put("groomId", groom.getId());
        return body;
    }

    private long createSession(LocalDate date, String intensity) throws Exception {
        String body = mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)),
                        sessionBody(date, 1600, intensity))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    /** Buổi của hôm nay (đặt thẳng vào DB vì API chỉ đặt từ ngày mai) để thử hoàn thành, nhập chỉ số, đánh giá. */
    private long todaySession(String intensity) {
        var s = session(plan, TODAY, java.time.LocalTime.of(8, 0), 1600,
                com.rtms.entity.enums.SessionIntensity.valueOf(intensity), com.rtms.entity.enums.SessionStatus.PLANNED);
        s.setGroom(groom);
        sessions.save(s);
        return s.getId();
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/training-sessions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/threshold-alerts")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyTheResponsibleTrainerAddsSessions() throws Exception {
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PLANNED"))
                .andExpect(jsonPath("$.groomId").value(groom.getId())).andExpect(jsonPath("$.warnings.length()").value(0));
        for (var other : List.of(otherTrainer, vet, groom, owner)) {
            mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(other)), sessionBody(FRIDAY, 1600, "LIGHT")))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void managerSchedulesMissingShiftIs400AndShiftRulesAre409WithCode() throws Exception {
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(manager)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.shift").value("MORNING"))
                .andExpect(jsonPath("$.startTime").value("08:00:00")).andExpect(jsonPath("$.endTime").value("12:00:00"));

        Map<String, Object> noShift = sessionBody(FRIDAY, 1600, "LIGHT");
        noShift.remove("shift");
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), noShift))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.shift").value("Vui lòng chọn ca tập (MORNING hoặc AFTERNOON)."));

        // cùng ngựa, cùng ca
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIFT_ALREADY_BOOKED_FOR_HORSE"));

        // Head Trainer khác đặt ngựa của mình vào ca đã có người giữ
        Horse other = horse("HF2090", "Bão Tố", 5, HealthStatus.ELIGIBLE);
        other.setTrainer(otherTrainer);
        horses.save(other);
        TrainingPlan otherPlan = plan(other, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(30));
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", otherPlan.getId()).with(as(otherTrainer)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIFT_HELD"));
    }

    @Test
    void fourthHorseInAShiftIsRefusedWithShiftFull() throws Exception {
        for (int i = 0; i < 2; i++) {
            Horse h = horse("HF21" + i, "Ngựa " + i, 5, HealthStatus.ELIGIBLE);
            TrainingPlan p = plan(h, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(30));
            // Mỗi ngựa một Groom khác nhau (hoặc chưa giao) vì một Groom không được giao hai buổi trùng ca.
            Map<String, Object> body = sessionBody(THURSDAY, 1600, "LIGHT");
            body.remove("groomId");
            mvc.perform(withBody(post("/api/training-plans/{id}/sessions", p.getId()).with(as(trainer)), body))
                    .andExpect(status().isCreated());
        }
        createSession(THURSDAY, "LIGHT");
        Horse fourth = horse("HF2199", "Ngựa thứ tư", 5, HealthStatus.ELIGIBLE);
        TrainingPlan p4 = plan(fourth, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(30));
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", p4.getId()).with(as(trainer)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIFT_FULL"));
    }

    @Test
    void oneGroomCanTakeTwoHorsesInTheSameShift() throws Exception {
        createSession(THURSDAY, "LIGHT");
        Horse other = horse("HF2095", "Bão Cát", 5, HealthStatus.ELIGIBLE);
        TrainingPlan otherPlan = plan(other, TrainingPhase.BUILD, TODAY.minusDays(3), TODAY.plusDays(30));
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", otherPlan.getId()).with(as(trainer)), sessionBody(THURSDAY, 1600, "LIGHT")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.groomId").value(groom.getId()));
    }

    @Test
    void bodyAndRuleErrorsAreReportedInVietnamese() throws Exception {
        Map<String, Object> noSurface = sessionBody(THURSDAY, 1600, "LIGHT");
        noSurface.remove("surface");
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), noSurface))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.surface").value("Vui lòng chọn mặt sân."));

        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), sessionBody(THURSDAY, 150, "LIGHT")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(containsString("200 đến 5000")));
    }

    @Test
    void sessionOutsideTheTemplateComesBackWithWarnings() throws Exception {
        mvc.perform(withBody(post("/api/training-plans/{id}/sessions", plan.getId()).with(as(trainer)), sessionBody(THURSDAY, 4500, "LIGHT")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.warnings.length()").value(1))
                .andExpect(jsonPath("$.warnings[0]").value(containsString("4500 m")));
    }

    @Test
    void boardIsForStaffAndGroomsButNotOwners() throws Exception {
        createSession(THURSDAY, "LIGHT");
        mvc.perform(get("/api/training-sessions").param("date", THURSDAY.toString()).with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/training-sessions").param("date", THURSDAY.toString()).with(as(groom)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/training-sessions").param("date", THURSDAY.toString()).with(as(otherGroom)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/training-sessions").with(as(owner))).andExpect(status().isForbidden());
    }

    @Test
    void groomListIsForHeadTrainerAndHasOnlyActiveGroomsSortedByName() throws Exception {
        groom.setFullName("Trần Minh Tuấn");
        otherGroom.setFullName("Nguyễn Văn An");
        users.save(groom);
        users.save(otherGroom);
        User gone = user("groom3@flow2.test", RoleCode.GROOM);
        gone.setActive(false);
        users.save(gone);

        String body = mvc.perform(get("/api/training-sessions/grooms").with(as(trainer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<Long> ids = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        json.readTree(body).forEach(n -> {
            ids.add(n.get("id").asLong());
            names.add(n.get("fullName").asText());
        });
        org.junit.jupiter.api.Assertions.assertTrue(ids.contains(groom.getId()) && ids.contains(otherGroom.getId()));
        org.junit.jupiter.api.Assertions.assertFalse(ids.contains(gone.getId()), "Groom đã khoá không được xuất hiện");
        org.junit.jupiter.api.Assertions.assertFalse(ids.contains(trainer.getId()), "chỉ trả Groom");
        List<String> sorted = new java.util.ArrayList<>(names);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        org.junit.jupiter.api.Assertions.assertEquals(sorted, names, "xếp theo tên");
        for (var other : List.of(groom, vet, owner, manager)) {
            mvc.perform(get("/api/training-sessions/grooms").with(as(other))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/training-sessions/grooms")).andExpect(status().isUnauthorized());
    }

    @Test
    void moveAndCancelAreForTheTrainerOnlyAndTheGroomCannotBeChanged() throws Exception {
        long id = createSession(THURSDAY, "LIGHT");
        mvc.perform(withBody(put("/api/training-sessions/{id}", id).with(as(trainer)), sessionBody(FRIDAY, 1200, "LIGHT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sessionDate").value(FRIDAY.toString()));
        mvc.perform(withBody(put("/api/training-sessions/{id}", id).with(as(groom)), sessionBody(SATURDAY, 1200, "LIGHT")))
                .andExpect(status().isForbidden());

        // Head Trainer không còn đổi được Groom: endpoint đã bỏ, Groom luôn do hệ thống lấy theo ngày tập.
        mvc.perform(withBody(put("/api/training-sessions/{id}/groom", id).with(as(trainer)), Map.of("groomId", otherGroom.getId())))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isNotEqualTo(200));
        mvc.perform(get("/api/training-sessions/{id}", id).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.groomId").value(groom.getId()));

        mvc.perform(withBody(post("/api/training-sessions/{id}/cancel", id).with(as(trainer)), Map.of("reason", " ")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.reason").exists());
        mvc.perform(withBody(post("/api/training-sessions/{id}/cancel", id).with(as(trainer)), Map.of("reason", "Mưa to")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        mvc.perform(withBody(post("/api/training-sessions/{id}/cancel", id).with(as(trainer)), Map.of("reason", "Lại huỷ")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ratingOutsideOneToFiveIsAFieldError() throws Exception {
        long id = todaySession("LIGHT");
        mvc.perform(post("/api/training-sessions/{id}/start", id).with(as(trainer))).andExpect(status().isOk());
        mvc.perform(post("/api/training-sessions/{id}/complete", id).with(as(trainer))).andExpect(status().isOk());
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", id).with(as(trainer)), Map.of("rating", 6)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.rating").value("Điểm đánh giá từ 1 đến 5."));
    }

    @Test
    void vitalSignsAndAlertsAreForVetsAndTrainersOnly() throws Exception {
        long id = todaySession("HEAVY");
        mvc.perform(post("/api/training-sessions/{id}/start", id).with(as(groom))).andExpect(status().isOk());
        mvc.perform(post("/api/training-sessions/{id}/complete", id).with(as(groom))).andExpect(status().isOk());
        Map<String, Object> vitals = Map.of("heartRateBpm", 230, "temperatureC", 38.0);

        for (var other : List.of(groom, trainer, manager, owner)) {
            mvc.perform(withBody(post("/api/training-sessions/{id}/vital-signs", id).with(as(other)), vitals)).andExpect(status().isForbidden());
        }
        mvc.perform(withBody(post("/api/training-sessions/{id}/vital-signs", id).with(as(vet)), Map.of("heartRateBpm", 230)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.temperatureC").exists());
        mvc.perform(withBody(post("/api/training-sessions/{id}/vital-signs", id).with(as(vet)), vitals))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.alerts.length()").value(1))
                .andExpect(jsonPath("$.alerts[0].metric").value("HEART_RATE"));

        mvc.perform(get("/api/threshold-alerts").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].handled").value(false));
        mvc.perform(get("/api/threshold-alerts").with(as(otherTrainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/training-sessions/vital-signs").param("alertsOnly", "true").with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].sessionId").value(id))
                .andExpect(jsonPath("$.items[0].alerts[0].metric").value("HEART_RATE"));
        mvc.perform(get("/api/threshold-alerts").with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(get("/api/threshold-alerts").with(as(owner))).andExpect(status().isForbidden());
    }

    @Test
    void alertIsHandledOnceByTheVetOnly() throws Exception {
        long id = todaySession("HEAVY");
        mvc.perform(post("/api/training-sessions/{id}/start", id).with(as(trainer))).andExpect(status().isOk());
        mvc.perform(post("/api/training-sessions/{id}/complete", id).with(as(trainer))).andExpect(status().isOk());
        String body = mvc.perform(withBody(post("/api/training-sessions/{id}/vital-signs", id).with(as(vet)),
                Map.of("heartRateBpm", 235, "temperatureC", 38.0))).andReturn().getResponse().getContentAsString();
        long alertId = json.readTree(body).get("alerts").get(0).get("id").asLong();

        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertId).with(as(trainer))).andExpect(status().isForbidden());
        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertId).with(as(manager))).andExpect(status().isForbidden());
        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertId).with(as(otherTrainer))).andExpect(status().isForbidden());
        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertId).with(as(vet))).andExpect(status().isOk())
                .andExpect(jsonPath("$.handled").value(true)).andExpect(jsonPath("$.handledById").value(vet.getId()));
        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertId).with(as(vet))).andExpect(status().isConflict());
        mvc.perform(put("/api/threshold-alerts/{id}/handle", 99999).with(as(vet))).andExpect(status().isNotFound());
    }

    @Test
    void fullPathFromPlanToEvaluation() throws Exception {
        long id = todaySession("HEAVY");

        mvc.perform(post("/api/training-sessions/{id}/start", id).with(as(groom))).andExpect(status().isOk());
        mvc.perform(post("/api/training-sessions/{id}/complete", id).with(as(groom))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
        String vitalBody = mvc.perform(withBody(post("/api/training-sessions/{id}/vital-signs", id).with(as(vet)),
                Map.of("heartRateBpm", 232, "temperatureC", 38.9, "respiratoryRate", 60)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.alerts.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        JsonNode alertNode = json.readTree(vitalBody).get("alerts").get(0);

        mvc.perform(put("/api/threshold-alerts/{id}/handle", alertNode.get("id").asLong()).with(as(vet))).andExpect(status().isOk());
        mvc.perform(withBody(post("/api/training-sessions/{id}/evaluate", id).with(as(trainer)),
                        Map.of("rating", 4, "comment", "Tốt nhưng nhịp tim cao", "videoUrls", List.of("https://v.test/a"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.videoUrls[0]").value("https://v.test/a"));
        mvc.perform(get("/api/training-sessions/{id}", id).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerComment").value("Tốt nhưng nhịp tim cao"));
        mvc.perform(get("/api/training-plans/{id}", plan.getId()).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(1)).andExpect(jsonPath("$.sessions[0].rating").value(4));
    }
}
