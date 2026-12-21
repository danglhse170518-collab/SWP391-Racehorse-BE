package com.rtms.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:swaggerredirect;MODE=MySQL")
@AutoConfigureMockMvc
class SwaggerRedirectTest {
    @Autowired MockMvc mvc;

    @Test
    void rootRedirectsAnonymousVisitorsToSwagger() throws Exception {
        mvc.perform(get("/")).andExpect(status().isFound())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(head("/")).andExpect(status().isFound())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void otherRequestsStillRequireAuthentication() throws Exception {
        mvc.perform(post("/")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/horses")).andExpect(status().isUnauthorized());
    }
}
