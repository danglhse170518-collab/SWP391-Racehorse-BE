package com.rtms.controller;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API yêu cầu huỷ buổi tập của Groom: quyền theo vai trò, mã lỗi và hình dạng phản hồi. */
class SessionCancelRequestControllerTest extends TrainingControllerTestBase {

    private TrainingSession session;

    @BeforeEach
    void session() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, TODAY.minusDays(1), TODAY.plusDays(30));
        session = session(plan, THURSDAY, ShiftType.MORNING.start(), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session.setShift(ShiftType.MORNING);
        session.setGroom(groom);
        sessions.save(session);
    }

    private long request(String reason) throws Exception {
        String body = mvc.perform(withBody(post("/api/training-sessions/{id}/cancel-requests", session.getId()).with(as(groom)),
                        Map.of("reason", reason))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    @Test
    void onlyTheAssignedGroomCreatesAndBlankReasonIsRejected() throws Exception {
        var url = "/api/training-sessions/{id}/cancel-requests";
        mvc.perform(withBody(post(url, session.getId()), Map.of("reason", "x"))).andExpect(status().isUnauthorized());
        for (var other : new com.rtms.entity.User[]{trainer, vet, manager, owner}) {
            mvc.perform(withBody(post(url, session.getId()).with(as(other)), Map.of("reason", "x"))).andExpect(status().isForbidden());
        }
        mvc.perform(withBody(post(url, session.getId()).with(as(otherGroom)), Map.of("reason", "x"))).andExpect(status().isForbidden());
        mvc.perform(withBody(post(url, session.getId()).with(as(groom)), Map.of("reason", " ")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.reason").exists());
        request("Ngựa khập khiễng");
        mvc.perform(withBody(post(url, session.getId()).with(as(groom)), Map.of("reason", "Lại gửi")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_REQUEST_EXISTS"));
    }

    @Test
    void trainerSeesTheRequestAndApprovesIt() throws Exception {
        long id = request("Ngựa khập khiễng");

        mvc.perform(get("/api/training-session-cancel-requests").param("status", "PENDING").with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].sessionId").value(session.getId()))
                .andExpect(jsonPath("$[0].horseCode").value("HF2001"))
                .andExpect(jsonPath("$[0].reason").value("Ngựa khập khiễng"));
        mvc.perform(get("/api/training-session-cancel-requests").with(as(otherTrainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/training-session-cancel-requests").with(as(vet))).andExpect(status().isForbidden());
        mvc.perform(get("/api/training-session-cancel-requests")).andExpect(status().isUnauthorized());

        mvc.perform(post("/api/training-session-cancel-requests/{id}/approve", id).with(as(otherTrainer)))
                .andExpect(status().isForbidden());
        mvc.perform(withBody(post("/api/training-session-cancel-requests/{id}/approve", id).with(as(trainer)), Map.of("note", "Đã rõ")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get("/api/training-sessions/{id}", session.getId()).with(as(trainer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        mvc.perform(post("/api/training-session-cancel-requests/{id}/approve", id).with(as(trainer)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_REQUEST_CLOSED"));
    }

    @Test
    void rejectNeedsAReasonAndKeepsTheSession() throws Exception {
        long id = request("Ngựa khập khiễng");

        mvc.perform(withBody(post("/api/training-session-cancel-requests/{id}/reject", id).with(as(trainer)), Map.of("reason", " ")))
                .andExpect(status().isBadRequest());
        mvc.perform(withBody(post("/api/training-session-cancel-requests/{id}/reject", id).with(as(trainer)), Map.of("reason", "Ngựa ổn")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.handleNote").value("Ngựa ổn"));
        mvc.perform(get("/api/training-sessions/{id}", session.getId()).with(as(trainer)))
                .andExpect(jsonPath("$.status").value("PLANNED"));
        mvc.perform(get("/api/training-session-cancel-requests").with(as(groom)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("REJECTED"));
    }
}
