package com.rtms.controller;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** flow02-post-demo-backend: hợp đồng HTTP của endpoint luật và xem trước người phụ trách. */
class Flow02PostDemoControllerTest extends TrainingControllerTestBase {

    @Test
    void rulesEndpointIsReadableByAnyLoggedInUserOnly() throws Exception {
        mvc.perform(get("/api/training/rules")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/training/rules").with(as(groom))).andExpect(status().isOk())
                .andExpect(jsonPath("$.distanceM.min").value(200))
                .andExpect(jsonPath("$.distanceM.max").value(5000))
                .andExpect(jsonPath("$.shifts[0].code").value("MORNING"))
                .andExpect(jsonPath("$.intensityMixWarning.minSessions").value(5))
                .andExpect(jsonPath("$.workoutTypes[0]").value("ENDURANCE"));
    }

    @Test
    void assigneePreviewIsNotShadowedByTheIdRouteAndChecksRoleAndInput() throws Exception {
        String url = "/api/training-sessions/assignee-preview?horseId=" + horse.getId() + "&date=" + TODAY.plusDays(1);
        mvc.perform(get(url).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.groom.id").value(groom.getId()))
                .andExpect(jsonPath("$.substitute").value(false));
        mvc.perform(get(url).with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/training-sessions/assignee-preview?horseId=" + horse.getId()).with(as(trainer)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/training-sessions/assignee-preview?horseId=999999&date=" + TODAY).with(as(trainer)))
                .andExpect(status().isNotFound());
    }
}
