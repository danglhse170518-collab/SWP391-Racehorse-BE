package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.JwtService;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.StallStatus;
import com.rtms.repository.*;
import com.rtms.service.CloudinaryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.registration.enabled=true")
@AutoConfigureMockMvc
@Transactional
class OwnerAdmissionJourneyTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired HorseRepository horses;
    @Autowired StallRepository stalls;
    @Autowired StableAreaRepository areas;
    @Autowired HorseAdmissionRepository admissions;
    @Autowired StallAssignmentRepository assignments;
    @Autowired JwtService jwt;
    @MockitoBean CloudinaryService cloudinary;

    @Test
    void registeredOwnerSubmitsHorseAndManagerAdmitsItIntoChosenStall() throws Exception {
        var registration = mvc.perform(post("/api/auth/register").contentType("application/json").content("""
                {"fullName":"Chủ ngựa thử nghiệm","email":"journey-owner@rtms.local","phone":"0918888777",
                 "password":"JourneyOwner@123","confirmPassword":"JourneyOwner@123"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("HORSE_OWNER"))
                .andReturn().getResponse().getContentAsString();
        String ownerHeader = "Bearer " + json.readTree(registration).path("accessToken").asText();
        long ownerId = json.readTree(registration).path("user").path("id").asLong();
        var creation = mvc.perform(post("/api/horses").header("Authorization", ownerHeader)
                        .contentType("application/json").content("{\"name\":\"Journey Horse\",\"sex\":\"MALE\",\"external\":false}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(ownerId))
                .andExpect(jsonPath("$.registrationStatus").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        long horseId = json.readTree(creation).path("id").asLong();
        when(cloudinary.upload(any(), eq(true))).thenReturn(new CloudinaryService.Asset(
                "https://res.cloudinary.com/test/journey.png", "journey-photo", "image"));
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/horses/" + horseId + "/photo")
                        .file(new MockMultipartFile("file", "horse.png", "image/png", new byte[]{1}))
                        .header("Authorization", ownerHeader))
                .andExpect(status().isOk());
        mvc.perform(post("/api/horses/" + horseId + "/submit").header("Authorization", ownerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrationStatus").value("SUBMITTED"));

        var manager = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        manager.setMustChangePassword(false);
        users.saveAndFlush(manager);
        String managerHeader = "Bearer " + jwt.issue(manager).value();
        var area = areas.saveAndFlush(StableArea.builder().name("Journey test area").build());
        var stall = stalls.saveAndFlush(Stall.builder().area(area).code("JOURNEY-01").build());
        mvc.perform(get("/api/horses").param("registrationStatus", "SUBMITTED")
                        .header("Authorization", managerHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + horseId + ")].name").value("Journey Horse"));
        mvc.perform(post("/api/horses/" + horseId + "/approve").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"stallId\":" + stall.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationStatus").value("APPROVED"))
                .andExpect(jsonPath("$.lifeStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.stallId").value(stall.getId()));

        assertThat(horses.findById(horseId).orElseThrow().getStall().getId()).isEqualTo(stall.getId());
        assertThat(stalls.findById(stall.getId()).orElseThrow().getStatus()).isEqualTo(StallStatus.OCCUPIED);
        assertThat(admissions.findAll()).anySatisfy(admission -> {
            assertThat(admission.getHorse().getId()).isEqualTo(horseId);
            assertThat(admission.getStatus()).isEqualTo(AdmissionStatus.ADMITTED);
            assertThat(admission.getDecidedBy().getId()).isEqualTo(manager.getId());
        });
        assertThat(assignments.findAll()).anySatisfy(assignment -> {
            assertThat(assignment.getHorse().getId()).isEqualTo(horseId);
            assertThat(assignment.getStall().getId()).isEqualTo(stall.getId());
            assertThat(assignment.getMovedOutAt()).isNull();
        });
        mvc.perform(get("/api/horses/" + horseId).header("Authorization", ownerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lifeStatus").value("ACTIVE"));
    }
}
