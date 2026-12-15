package com.rtms.controller;

import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.AuthService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    private static final String PASSWORD = "Secret@123";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        users.findByEmailIgnoreCase("trainer@rtms.local").ifPresent(users::delete);
        users.findByEmailIgnoreCase("owner@rtms.local").ifPresent(users::delete);
        // Các test khác dùng chung H2 có thể đã đổi mật khẩu admin: đưa về đúng trạng thái seed (mật khẩu tạm, phải đổi).
        users.findByEmailIgnoreCase("admin@rtms.local").ifPresent(admin -> {
            admin.setPasswordHash(encoder.encode("Admin@123"));
            admin.setMustChangePassword(true);
            admin.setFailedLoginCount(0);
            admin.setLockedUntil(null);
            users.save(admin);
        });
    }

    private User createUser(String email, RoleCode role, boolean active, boolean verified, boolean mustChange) {
        Role r = roles.findByCode(role).orElseThrow();
        return users.save(User.builder().role(r).fullName("Test " + role).email(email)
                .phone("0911" + String.format("%06d", Math.abs(email.hashCode()) % 1_000_000))
                .passwordHash(encoder.encode(PASSWORD)).active(active).emailVerified(verified)
                .mustChangePassword(mustChange).build());
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new java.util.HashMap<>(java.util.Map.of(
                        "email", email, "password", password)))));
    }

    private String token(ResultActions r) throws Exception {
        JsonNode body = json.readTree(r.andReturn().getResponse().getContentAsString());
        return body.get("accessToken").asText();
    }

    @Test
    void loginSuccessReturnsTokenAndRole() throws Exception {
        createUser("trainer@rtms.local", RoleCode.HEAD_TRAINER, true, true, false);

        ResultActions r = login("TRAINER@rtms.local", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andExpect(jsonPath("$.user.role").value("HEAD_TRAINER"));

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token(r)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("trainer@rtms.local"));
    }

    @Test
    void wrongEmailAndWrongPasswordGiveSameMessage() throws Exception {
        createUser("trainer@rtms.local", RoleCode.HEAD_TRAINER, true, true, false);

        login("nobody@rtms.local", PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(AuthService.MSG_BAD_CREDENTIALS));
        login("trainer@rtms.local", "wrong-pass").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(AuthService.MSG_BAD_CREDENTIALS));
    }

    @Test
    void fiveFailuresLockTheAccountEvenForCorrectPassword() throws Exception {
        createUser("trainer@rtms.local", RoleCode.HEAD_TRAINER, true, true, false);

        for (int i = 0; i < 4; i++) {
            login("trainer@rtms.local", "wrong-pass").andExpect(status().isUnauthorized());
        }
        login("trainer@rtms.local", "wrong-pass").andExpect(status().isLocked());
        login("trainer@rtms.local", PASSWORD).andExpect(status().isLocked());

        User u = users.findByEmailIgnoreCase("trainer@rtms.local").orElseThrow();
        assertThat(u.getLockedUntil()).isAfter(LocalDateTime.now().plusMinutes(4));

        // Lock expired -> can log in again
        u.setLockedUntil(LocalDateTime.now().minusSeconds(1));
        users.save(u);
        login("trainer@rtms.local", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void inactiveAccountCannotLogIn() throws Exception {
        createUser("trainer@rtms.local", RoleCode.HEAD_TRAINER, false, true, false);
        login("trainer@rtms.local", PASSWORD).andExpect(status().isForbidden());
    }

    @Test
    void unverifiedHorseOwnerCannotLogIn() throws Exception {
        createUser("owner@rtms.local", RoleCode.HORSE_OWNER, true, false, false);
        login("owner@rtms.local", PASSWORD).andExpect(status().isForbidden());
    }

    @Test
    void firstLoginMustChangePasswordBeforeUsingOtherApis() throws Exception {
        // Seeded Club Manager has a temporary password
        ResultActions r = login("admin@rtms.local", "Admin@123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        String temp = token(r);

        mvc.perform(get("/api/horses").header("Authorization", "Bearer " + temp))
                .andExpect(status().isForbidden());

        ResultActions changed = mvc.perform(post("/api/auth/change-password")
                        .header("Authorization", "Bearer " + temp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Admin@123\",\"newPassword\":\"NewPass@456\",\"confirmPassword\":\"NewPass@456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        // Old token is discarded, new one works
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + temp))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token(changed)))
                .andExpect(status().isOk());

        login("admin@rtms.local", "NewPass@456").andExpect(status().isOk());
    }

    @Test
    void logoutDiscardsToken() throws Exception {
        createUser("trainer@rtms.local", RoleCode.HEAD_TRAINER, true, true, false);
        String t = token(login("trainer@rtms.local", PASSWORD));

        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + t))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + t))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedApiWithoutTokenIs401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidBodyIs400() throws Exception {
        login("not-an-email", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }
}
