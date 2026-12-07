package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.PasswordResetCodeRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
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

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Quên mật khẩu (BR-04): email → mã 6 số → mật khẩu mới; mã 30 phút, dùng một lần, sai tối đa 5 lần. */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetTest {

    private static final String OLD = "OldSecret@123";
    private static final String NEW = "NewSecret@456";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordResetCodeRepository codes;
    @Autowired PasswordEncoder encoder;
    @MockitoBean EmailService emailService;

    private User user(boolean mustChange) {
        int n = SEQ.incrementAndGet();
        return users.save(User.builder().role(roles.findByCode(RoleCode.HEAD_TRAINER).orElseThrow())
                .fullName("Reset " + n).email("reset" + n + "-" + System.nanoTime() % 100000 + "@test.local")
                .phone(String.format("083%07d", (int) (System.nanoTime() % 10_000_000)))
                .passwordHash(encoder.encode(OLD)).active(true).emailVerified(true)
                .mustChangePassword(mustChange).failedLoginCount(5)
                .lockedUntil(LocalDateTime.now().plusMinutes(5)).build());
    }

    private ResultActions postJson(String path, Map<String, ?> body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson("/api/auth/login", Map.of("email", email, "password", password));
    }

    private Map<String, String> reset(String email, String code, String password) {
        return new HashMap<>(Map.of("email", email, "code", code, "newPassword", password, "confirmPassword", password));
    }

    @Test
    void ownerOfEmailResetsPasswordUnlocksAccountAndOldSessionsEnd() throws Exception {
        User u = user(true);
        u.setLockedUntil(null);
        users.save(u);
        String oldToken = json.readTree(login(u.getEmail(), OLD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asText();
        u.setLockedUntil(LocalDateTime.now().plusMinutes(5));
        users.save(u);

        postJson("/api/auth/forgot-password", Map.of("email", u.getEmail().toUpperCase()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").isNotEmpty());
        String code = EmailCodes.lastCode(emailService, u.getEmail());

        postJson("/api/auth/verify-reset-code", Map.of("email", u.getEmail(), "code", code)).andExpect(status().isOk());
        var mismatch = reset(u.getEmail(), code, NEW);
        mismatch.put("confirmPassword", "Other@4567");
        postJson("/api/auth/reset-password", mismatch).andExpect(status().isBadRequest());
        postJson("/api/auth/reset-password", reset(u.getEmail(), code, NEW)).andExpect(status().isOk());

        login(u.getEmail(), OLD).andExpect(status().isUnauthorized());
        login(u.getEmail(), NEW).andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePassword").value(false));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized());
        postJson("/api/auth/reset-password", reset(u.getEmail(), code, "Again@78901")).andExpect(status().isBadRequest());
    }

    @Test
    void unknownEmailGetsSameAnswerAndNoEmail() throws Exception {
        postJson("/api/auth/forgot-password", Map.of("email", "nobody-" + System.nanoTime() + "@test.local"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").isNotEmpty());
        verify(emailService, never()).send(anyString(), anyString(), anyString());
        postJson("/api/auth/verify-reset-code", Map.of("email", "nobody@test.local", "code", "123456"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fiveWrongCodesKillTheCodeAndResendIsThrottled() throws Exception {
        User u = user(false);
        postJson("/api/auth/forgot-password", Map.of("email", u.getEmail())).andExpect(status().isOk());
        postJson("/api/auth/forgot-password", Map.of("email", u.getEmail())).andExpect(status().isOk());
        verify(emailService, times(1)).send(org.mockito.ArgumentMatchers.eq(u.getEmail()), anyString(), anyString());

        String code = EmailCodes.lastCode(emailService, u.getEmail());
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            postJson("/api/auth/verify-reset-code", Map.of("email", u.getEmail(), "code", wrong))
                    .andExpect(status().isBadRequest());
        }
        postJson("/api/auth/reset-password", reset(u.getEmail(), code, NEW)).andExpect(status().isBadRequest());
        login(u.getEmail(), OLD).andExpect(status().is4xxClientError());
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        User u = user(false);
        postJson("/api/auth/forgot-password", Map.of("email", u.getEmail())).andExpect(status().isOk());
        String code = EmailCodes.lastCode(emailService, u.getEmail());
        var rc = codes.findFirstByUserAndUsedAtIsNullOrderByIdDesc(u).orElseThrow();
        rc.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        codes.save(rc);
        postJson("/api/auth/reset-password", reset(u.getEmail(), code, NEW)).andExpect(status().isBadRequest());
    }
}
