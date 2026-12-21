package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API quản lý tài khoản: chỉ Club Manager; mật khẩu tạm đăng nhập được; token cũ bị thu hồi. */
@SpringBootTest
@AutoConfigureMockMvc
class StaffAccountControllerTest {

    private static final String PASSWORD = "Secret@123";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired com.rtms.config.AppProperties appProperties;

    private User createUser(RoleCode role) {
        int n = SEQ.incrementAndGet();
        String tag = System.nanoTime() % 100_000 + "-" + n;
        return users.save(User.builder().role(roles.findByCode(role).orElseThrow()).fullName("Ctl " + role)
                .email("ctl-" + tag + "@staff.test")
                .phone(String.format("096%07d", (int) (System.nanoTime() % 10_000_000)))
                .passwordHash(encoder.encode(PASSWORD)).active(true).emailVerified(true)
                .mustChangePassword(false).build());
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private String token(String email, String password) throws Exception {
        JsonNode body = json.readTree(login(email, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        return "Bearer " + body.get("accessToken").asText();
    }

    @Test
    void onlyClubManagerCanUseTheApi() throws Exception {
        User groom = createUser(RoleCode.GROOM);
        mvc.perform(get("/api/staff-accounts").header(HttpHeaders.AUTHORIZATION, token(groom.getEmail(), PASSWORD)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/staff-accounts")).andExpect(status().isUnauthorized());
    }

    @Test
    void groupSeparatesManagersStaffAndOwners() throws Exception {
        User manager = createUser(RoleCode.CLUB_MANAGER);
        createUser(RoleCode.GROOM);
        createUser(RoleCode.HORSE_OWNER);
        String auth = token(manager.getEmail(), PASSWORD);
        mvc.perform(get("/api/staff-accounts").param("group", "managers").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.role != 'CLUB_MANAGER')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.role == 'CLUB_MANAGER')]").isNotEmpty())
                // Quản lý gốc (ADMIN_EMAIL) không hiện trong danh sách.
                .andExpect(jsonPath("$.items[?(@.email == '" + appProperties.seed().adminEmail() + "')]").isEmpty());
        mvc.perform(get("/api/staff-accounts").param("q", appProperties.seed().adminEmail())
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/staff-accounts").param("group", "staff").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.role == 'CLUB_MANAGER' || @.role == 'HORSE_OWNER')]").isEmpty())
                .andExpect(jsonPath("$.items[?(@.role == 'GROOM')]").isNotEmpty());
        mvc.perform(get("/api/staff-accounts").param("group", "owners").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.role != 'HORSE_OWNER')]").isEmpty());
        mvc.perform(get("/api/staff-accounts").param("group", "staff").param("role", "CLUB_MANAGER")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/staff-accounts").param("group", "x").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rolesListsEveryRoleExceptHorseOwner() throws Exception {
        User manager = createUser(RoleCode.CLUB_MANAGER);
        mvc.perform(get("/api/staff-accounts/roles").header(HttpHeaders.AUTHORIZATION, token(manager.getEmail(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.code == 'HORSE_OWNER')]").isEmpty())
                .andExpect(jsonPath("$[?(@.code == 'VETERINARIAN')].name").value("Bác sĩ thú y"));
    }

    @Test
    void createdStaffLogsInWithTemporaryPasswordAndMustChangeIt() throws Exception {
        User manager = createUser(RoleCode.CLUB_MANAGER);
        String auth = token(manager.getEmail(), PASSWORD);
        String email = "new-" + System.nanoTime() + "@staff.test";
        String phone = String.format("085%07d", (int) (System.nanoTime() % 10_000_000));

        String body = mvc.perform(post("/api/staff-accounts").header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("role", "GROOM", "fullName", "Groom Mới",
                                "email", email, "phone", phone))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.role").value("GROOM"))
                .andExpect(jsonPath("$.account.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String temp = json.readTree(body).get("temporaryPassword").asText();

        login(email, temp).andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(true));

        mvc.perform(post("/api/staff-accounts").header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("role", "GROOM", "fullName", "X",
                                "email", "bad-email", "phone", "+84912345678"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resetPasswordAndDeactivateRevokeExistingTokens() throws Exception {
        User manager = createUser(RoleCode.CLUB_MANAGER);
        User trainer = createUser(RoleCode.HEAD_TRAINER);
        String auth = token(manager.getEmail(), PASSWORD);
        String old = token(trainer.getEmail(), PASSWORD);
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, old)).andExpect(status().isOk());

        String body = mvc.perform(post("/api/staff-accounts/" + trainer.getId() + "/reset-password")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, old)).andExpect(status().isUnauthorized());
        login(trainer.getEmail(), PASSWORD).andExpect(status().isUnauthorized());

        String temp = json.readTree(body).get("temporaryPassword").asText();
        String fresh = token(trainer.getEmail(), temp);
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, fresh)).andExpect(status().isOk());

        Thread.sleep(20); // token cấp trước lúc khoá: tránh hai bước rơi vào cùng một mili giây của đồng hồ máy
        mvc.perform(post("/api/staff-accounts/" + trainer.getId() + "/deactivate")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, fresh)).andExpect(status().isUnauthorized());

        mvc.perform(post("/api/staff-accounts/" + trainer.getId() + "/reactivate")
                        .header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        login(trainer.getEmail(), temp).andExpect(status().isOk());
    }
}
