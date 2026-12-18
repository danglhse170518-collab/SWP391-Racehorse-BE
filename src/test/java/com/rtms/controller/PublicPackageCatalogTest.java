package com.rtms.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Trang chủ hiện bảng giá cho khách chưa đăng nhập: chỉ GET /api/packages là công khai. */
@SpringBootTest
@AutoConfigureMockMvc
class PublicPackageCatalogTest {

    @Autowired
    MockMvc mvc;

    @Test
    void guestSeesBothPackagesWithPrices() throws Exception {
        mvc.perform(get("/api/packages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packages.length()").value(2))
                .andExpect(jsonPath("$.packages[0].monthlyFee").isNumber())
                .andExpect(jsonPath("$.packages[1].features").isArray());
    }

    @Test
    void guestCannotReadOwnerDueOrChangeSettings() throws Exception {
        mvc.perform(get("/api/packages/due")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/packages/settings").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
