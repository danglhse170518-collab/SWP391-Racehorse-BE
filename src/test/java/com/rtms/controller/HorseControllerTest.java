package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.AuthUser;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.CloudinaryService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HorseControllerTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    UserRepository users;
    @Autowired
    RoleRepository roles;

    private Long ownerId;

    private Long ownerId() {
        if (ownerId == null) {
            ownerId = users.saveAndFlush(User.builder()
                    .fullName("Test owner")
                    .email("horse-tests-owner@rtms.local")
                    .role(roles.findByCode(RoleCode.HORSE_OWNER).orElseThrow())
                    .phone("0987654321")
                    .passwordHash("unused")
                    .active(true)
                    .emailVerified(true)
                    .mustChangePassword(false)
                    .build()).getId();
        }
        return ownerId;
    }

    @MockitoBean
    CloudinaryService cloudinary;

    private RequestPostProcessor as(RoleCode role, Long id) {
        var u = new AuthUser(id, "test@local", role, Set.of(), false, "test", Instant.now().plusSeconds(600));
        return authentication(new UsernamePasswordAuthenticationToken(u, null, u.authorities()));
    }

    @Test
    void horseApiRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/horses")).andExpect(status().isUnauthorized());
    }

    private long create() throws Exception {
        String body = mvc.perform(post("/api/horses")
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"Thunder\",\"sex\":\"MALE\",\"external\":false,\"microchipId\":\"123456789012345\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lifeStatus").value("PENDING_ADMISSION"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new ObjectMapper().readTree(body).get("id").asLong();
    }

    @Test
    void crudAndSoftDelete() throws Exception {
        long id = create();
        mvc.perform(get("/api/horses/" + id).with(as(RoleCode.CLUB_MANAGER, 1L))).andExpect(status().isOk());
        mvc.perform(put("/api/horses/" + id)
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"Storm\",\"sex\":\"MALE\",\"external\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Storm"));
        mvc.perform(get("/api/horses").param("search", "Storm").with(as(RoleCode.CLUB_MANAGER, 1L)))
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(delete("/api/horses/" + id).with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/horses/" + id).with(as(RoleCode.CLUB_MANAGER, 1L)))
                .andExpect(status().isNotFound());
    }

    @Test
    void certificateNumbersMayRepeatAndMicrochipsKeepLeadingZeros() throws Exception {
        for (String chip : List.of("", "   ", "000123456789012")) {
            mvc.perform(post("/api/horses").with(as(RoleCode.HORSE_OWNER, ownerId()))
                            .contentType("application/json")
                            .content("""
                                    {"name":"Storm","sex":"MALE","microchipId":"%s","registrationNo":"VN-001"}
                                    """.formatted(chip)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.code").value(Matchers.matchesPattern("HR-[0-9]{4,}")))
                    .andExpect(jsonPath("$.registrationNo").value("VN-001"))
                    .andExpect(jsonPath("$.microchipId").value(chip.isBlank() ? Matchers.nullValue() : Matchers.is(chip)));
        }
    }

    @Test
    void duplicateChipAndInvalidInput() throws Exception {
        create();
        mvc.perform(post("/api/horses")
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"Second\",\"sex\":\"MALE\",\"external\":false,\"microchipId\":\"123456789012345\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/horses")
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"\",\"sex\":\"MALE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownerCannotReadOthersHorseAndTrainerCannotWrite() throws Exception {
        long id = create();
        mvc.perform(get("/api/horses/" + id).with(as(RoleCode.HORSE_OWNER, 999L)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/horses").with(as(RoleCode.HORSE_OWNER, 999L)))
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(delete("/api/horses/" + id).with(as(RoleCode.HEAD_TRAINER, 2L)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/horses")).andExpect(status().isUnauthorized());
    }

    @Test
    void optionalParentsCanBeOmittedAndMissingParentsHaveSpecificErrors() throws Exception {
        for (String parent : List.of("sireId", "damId")) {
            mvc.perform(post("/api/horses")
                            .with(as(RoleCode.HORSE_OWNER, ownerId()))
                            .contentType("application/json")
                            .content("{\"name\":\"Child\",\"sex\":\"MALE\",\"" + parent + "\":99999999}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value(Matchers.containsString(parent.equals("sireId") ? "ngựa bố" : "ngựa mẹ")));
        }
        mvc.perform(post("/api/horses")
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"Child\",\"sex\":\"MALE\",\"sireId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sireId").exists());
        mvc.perform(post("/api/horses")
                        .with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json")
                        .content("{\"name\":\"Child without pedigree\",\"sex\":\"MALE\",\"sireId\":null,\"damId\":null}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registrationStatus").value("DRAFT"));
    }

    @Test
    void uploadPhotoAndDocumentBelongToHorse() throws Exception {
        long id = create();
        when(cloudinary.upload(any(), eq(true)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/photo.jpg", "photo", "image"));
        mvc.perform(multipart(HttpMethod.PUT, "/api/horses/" + id + "/photo")
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoUrl").value("https://res.cloudinary.com/test/photo.jpg"));
        when(cloudinary.upload(any(), eq(false)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/paper.pdf", "paper.pdf", "raw"));
        mvc.perform(multipart("/api/horses/" + id + "/documents")
                        .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", new byte[]{1}))
                        .param("docType", "OWNERSHIP_PROOF")
                        .with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.docType").value("OWNERSHIP_PROOF"));
        mvc.perform(get("/api/horses/" + id + "/documents").with(as(RoleCode.CLUB_MANAGER, 1L)))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(delete("/api/horses/" + id + "/documents/999999").with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isNotFound());
    }
}
