package com.rtms.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.servlet.multipart.max-file-size=2MB", "spring.servlet.multipart.max-request-size=3MB"})
@AutoConfigureMockMvc
class UploadLimitsControllerTest {
    @Autowired MockMvc mvc;

    @Test
    void authenticationIsRequiredForUploadSettings() throws Exception {
        mvc.perform(get("/api/upload-limits")).andExpect(status().isUnauthorized());
    }

    @Test
    void returnsConfiguredLimitsInsteadOfHardcodedDefaults() throws Exception {
        mvc.perform(get("/api/upload-limits").with(user("owner").roles("HORSE_OWNER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxFileBytes").value(2 * 1024 * 1024))
                .andExpect(jsonPath("$.maxRequestBytes").value(3 * 1024 * 1024))
                .andExpect(jsonPath("$.photoTypes").isArray());
    }
}
