package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.AuthService;
import com.rtms.service.EmailService;
import com.rtms.support.EmailCodes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

@SpringBootTest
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
    @MockitoBean EmailService emailService;

    private Map<String, Object> request() {
        return new HashMap<>(Map.of("fullName", "Chủ ngựa Test", "email", "OWNER-REGISTER@rtms.local",
                "phone", "+84901234567", "password", PASSWORD, "confirmPassword", PASSWORD));
    }

    private ResultActions register(Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    @Test
    void registrationCreatesUnverifiedOwnerWithProfileAndVerificationEnablesLogIn() throws Exception {
        var body = request();
        body.put("role", "CLUB_MANAGER");
        String response = register(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        var user = users.findByEmailIgnoreCase("owner-register@rtms.local").orElseThrow();
        assertThat(user.getRole().getCode()).isEqualTo(RoleCode.HORSE_OWNER);
        assertThat(user.getPhone()).isEqualTo("0901234567");
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(encoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(profiles.findById(user.getId())).isPresent();
        assertThat(response).doesNotContain("passwordHash", PASSWORD);

        var login = post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", "owner-register@rtms.local", "password", PASSWORD)));
        mvc.perform(login).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "OWNER-REGISTER@rtms.local",
                                "code", EmailCodes.lastCode(emailService, "owner-register@rtms.local")))))
                .andExpect(status().isOk());
        String token = json.readTree(mvc.perform(login).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("HORSE_OWNER"))
                .andReturn().getResponse().getContentAsString()).get("accessToken").asText();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("HORSE_OWNER"));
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
}
