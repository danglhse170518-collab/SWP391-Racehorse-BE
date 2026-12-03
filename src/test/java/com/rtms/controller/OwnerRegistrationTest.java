package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.registration.enabled=true")
@AutoConfigureMockMvc
@Transactional
class OwnerRegistrationTest {
    private static final String PASSWORD = "OwnerSecret@123";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired OwnerProfileRepository profiles;
    @Autowired PasswordEncoder encoder;
    @Autowired AuthService auth;

    private Map<String, Object> request() {
        return new HashMap<>(Map.of("fullName", "Chủ ngựa Test", "email", "OWNER-REGISTER@rtms.local",
                "phone", "+84901234567", "password", PASSWORD, "confirmPassword", PASSWORD));
    }

    private ResultActions register(Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    @Test
    void registrationCreatesOwnerProfileAndUsableSessionWithoutRoleEscalation() throws Exception {
        var body = request();
        body.put("role", "CLUB_MANAGER");
        String response = register(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value("owner-register@rtms.local"))
                .andExpect(jsonPath("$.user.phone").value("0901234567"))
                .andExpect(jsonPath("$.user.role").value("HORSE_OWNER"))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn().getResponse().getContentAsString();
        var user = users.findByEmailIgnoreCase("owner-register@rtms.local").orElseThrow();
        assertThat(user.getRole().getCode()).isEqualTo(RoleCode.HORSE_OWNER);
        assertThat(encoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(profiles.findById(user.getId())).isPresent();
        assertThat(response).doesNotContain("passwordHash", PASSWORD);
        String token = json.readTree(response).get("accessToken").asText();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("HORSE_OWNER"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "owner-register@rtms.local", "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("HORSE_OWNER"));
    }

    @Test
    void duplicateEmailAndNormalizedPhoneAreRejected() throws Exception {
        register(request()).andExpect(status().isCreated());
        var sameEmail = request();
        sameEmail.put("email", "owner-register@rtms.local");
        sameEmail.put("phone", "0911111111");
        register(sameEmail).andExpect(status().isConflict());
        var samePhone = request();
        samePhone.put("email", "other-owner@rtms.local");
        samePhone.put("phone", "0901234567");
        register(samePhone).andExpect(status().isConflict());
        assertThat(users.findByEmailIgnoreCase("other-owner@rtms.local")).isEmpty();
    }

    @Test
    void invalidAndMismatchedInputsDoNotCreateAccount() throws Exception {
        var invalid = request();
        invalid.put("phone", "123");
        register(invalid).andExpect(status().isBadRequest());
        var mismatched = request();
        mismatched.put("confirmPassword", "Different@123");
        register(mismatched).andExpect(status().isBadRequest());
        var unicodePassword = request();
        unicodePassword.put("password", "ệ".repeat(30));
        unicodePassword.put("confirmPassword", "ệ".repeat(30));
        register(unicodePassword).andExpect(status().isBadRequest());
        assertThat(users.findByEmailIgnoreCase("owner-register@rtms.local")).isEmpty();
    }

    @Test
    void disabledLocalRegistrationDoesNotCreateAccount() throws Exception {
        Object service = AopTestUtils.getUltimateTargetObject(auth);
        ReflectionTestUtils.setField(service, "registrationEnabled", false);
        try {
            register(request()).andExpect(status().isServiceUnavailable());
            assertThat(users.findByEmailIgnoreCase("owner-register@rtms.local")).isEmpty();
        } finally {
            ReflectionTestUtils.setField(service, "registrationEnabled", true);
        }
    }
}
