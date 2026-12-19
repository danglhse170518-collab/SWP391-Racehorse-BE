package com.rtms.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Bộ demo thường cũng có đủ 19 tài khoản manager, vet1-4, trainer1-4, groom1-6, owner1-4 và đều đăng nhập được. */
// Database riêng: dùng chung sẽ đổi thứ tự khởi tạo H2 của các test khác.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:demoaccounts;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class DemoAccountLoginTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @ParameterizedTest
    @CsvSource({"manager,CLUB_MANAGER", "vet1,VETERINARIAN", "vet2,VETERINARIAN", "vet3,VETERINARIAN", "vet4,VETERINARIAN",
            "trainer1,HEAD_TRAINER", "trainer2,HEAD_TRAINER", "trainer3,HEAD_TRAINER", "trainer4,HEAD_TRAINER",
            "groom1,GROOM", "groom2,GROOM", "groom3,GROOM", "groom4,GROOM", "groom5,GROOM", "groom6,GROOM",
            "owner1,HORSE_OWNER", "owner2,HORSE_OWNER", "owner3,HORSE_OWNER", "owner4,HORSE_OWNER"})
    void demoAccountCanLogIn(String name, String role) throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content(json.writeValueAsString(
                        Map.of("email", name + "@rtms.local", "password", DataInitializer.DEMO_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value(role));
    }
}
