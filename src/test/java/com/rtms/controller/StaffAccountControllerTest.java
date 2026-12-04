package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class StaffAccountControllerTest {

    private static final String MANAGER_EMAIL = "staff-manager@rtms.local";
    private static final String NEW_STAFF_EMAIL = "new-vet@rtms.local";
    private static final String PASSWORD = "Manager@123";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        users.findByEmailIgnoreCase(NEW_STAFF_EMAIL).ifPresent(users::delete);
        if (users.findByEmailIgnoreCase(MANAGER_EMAIL).isEmpty()) {
            users.save(User.builder().role(roles.findByCode(RoleCode.CLUB_MANAGER).orElseThrow())
                    .fullName("Manager Test").email(MANAGER_EMAIL).passwordHash(encoder.encode(PASSWORD))
                    .active(true).emailVerified(true).mustChangePassword(false).build());
        }
    }

    private String login(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asText();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void managerCreatesManagesAndLocksStaffAccount() throws Exception {
        String manager = login(MANAGER_EMAIL, PASSWORD);

        JsonNode created = body(call(post("/api/staff"), manager, Map.of(
                "fullName", "Bác sĩ Mới", "email", NEW_STAFF_EMAIL, "phone", "0387654329",
                "role", "VETERINARIAN")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.role").value("VETERINARIAN"))
                .andExpect(jsonPath("$.account.mustChangePassword").value(true)));
        long id = created.get("account").get("id").asLong();
        String tempPassword = created.get("temporaryPassword").asText();
        assertThat(tempPassword).hasSize(12);

        // Trùng email
        call(post("/api/staff"), manager, Map.of("fullName", "X", "email", NEW_STAFF_EMAIL, "role", "GROOM"))
                .andExpect(status().isConflict());
        // Không được cấp vai trò Quản lý hoặc Chủ ngựa
        call(post("/api/staff"), manager, Map.of("fullName", "X", "email", "x@rtms.local", "role", "CLUB_MANAGER"))
                .andExpect(status().isBadRequest());

        call(get("/api/staff?role=VETERINARIAN&search=bác sĩ mới"), manager, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));

        // Nhân viên đăng nhập bằng mật khẩu tạm: phải đổi mật khẩu trước
        String staff = login(NEW_STAFF_EMAIL, tempPassword);
        call(get("/api/horses"), staff, null).andExpect(status().isForbidden());
        JsonNode changed = body(call(post("/api/auth/change-password"), staff, Map.of(
                "currentPassword", tempPassword, "newPassword", "Vet@12345", "confirmPassword", "Vet@12345"))
                .andExpect(status().isOk()));
        staff = changed.get("accessToken").asText();
        call(get("/api/auth/me"), staff, null).andExpect(status().isOk());

        // Nhân viên không được vào chức năng quản lý tài khoản
        call(get("/api/staff"), staff, null).andExpect(status().isForbidden());

        // Đổi vai trò: token cũ hết hiệu lực
        call(put("/api/staff/" + id), manager, Map.of("fullName", "HLV Mới", "role", "HEAD_TRAINER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("HEAD_TRAINER"));
        call(get("/api/auth/me"), staff, null).andExpect(status().isUnauthorized());
        staff = login(NEW_STAFF_EMAIL, "Vet@12345");

        // Khoá tài khoản: token hết hiệu lực và không đăng nhập được
        call(patch("/api/staff/" + id + "/status"), manager, Map.of("active", false))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get("/api/auth/me"), staff, null).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", NEW_STAFF_EMAIL, "password", "Vet@12345"))))
                .andExpect(status().isForbidden());

        // Mở khoá + đặt lại mật khẩu
        call(patch("/api/staff/" + id + "/status"), manager, Map.of("active", true)).andExpect(status().isOk());
        String reset = body(call(post("/api/staff/" + id + "/reset-password"), manager, null)
                .andExpect(status().isOk())).get("temporaryPassword").asText();
        String again = login(NEW_STAFF_EMAIL, reset);
        call(get("/api/horses"), again, null).andExpect(status().isForbidden());
    }

    @Test
    void cannotDeactivateGroomWhoStillHasStalls() throws Exception {
        String manager = login(MANAGER_EMAIL, PASSWORD);
        User groom = users.findByEmailIgnoreCase("groom@rtms.local").orElseThrow();
        call(patch("/api/staff/" + groom.getId() + "/status"), manager, Map.of("active", false))
                .andExpect(status().isConflict());
    }

    @Test
    void managerAccountsAreNotReachableThroughStaffApi() throws Exception {
        String manager = login(MANAGER_EMAIL, PASSWORD);
        User admin = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        call(get("/api/staff/" + admin.getId()), manager, null).andExpect(status().isNotFound());
    }
}
