package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.User;
import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;
import com.rtms.service.TrainingTestBase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class InjuryLocationsTest extends TrainingTestBase {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EntityManager em;

    private RequestPostProcessor as(User user) {
        var me = auth(user);
        return authentication(new UsernamePasswordAuthenticationToken(me, null, me.authorities()));
    }

    private String path(String resource) {
        return "/api/horses/" + horse.getId() + "/" + resource;
    }

    private void reload() {
        em.flush();
        em.clear();
    }

    @Test
    void routineExamStoresOrderedLocationsWithoutSeverityAndAllowsCorrections() throws Exception {
        var response = mvc.perform(post(path("routine-exams")).with(as(vet)).contentType("application/json")
                        .content("""
                                {"healthStatus":"INJURED","weightKg":480,"injuryLocations":["Vai","Lưng","Móng"]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.injuryLocation").value("Vai"))
                .andExpect(jsonPath("$.injuryLocations").value(contains("Vai", "Lưng", "Móng")))
                .andReturn().getResponse();
        String edit = "/api/medical-records/" + json.readTree(response.getContentAsByteArray()).get("id").asLong();
        reload();
        mvc.perform(get(path("routine-exams")).with(as(vet)))
                .andExpect(jsonPath("$.items[0].injuryLocations").value(contains("Vai", "Lưng", "Móng")));
        mvc.perform(get(path("medical-history")).with(as(owner)))
                .andExpect(jsonPath("$.items[0].injuryLocations").value(contains("Vai", "Lưng", "Móng")));
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json")
                        .content("{\"injuryLocations\":[\"Móng\",\"Hông\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.injuryLocation").value("Móng"));
        reload();
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json").content("{\"diagnosis\":\"Đã kiểm tra\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.injuryLocations").value(contains("Móng", "Hông")));
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json").content("{\"injuryLocations\":[]}"))
                .andExpect(status().isOk());
        reload();
        mvc.perform(get(path("routine-exams")).with(as(vet)))
                .andExpect(jsonPath("$.items[0].injuryLocation").doesNotExist())
                .andExpect(jsonPath("$.items[0].injuryLocations").isArray())
                .andExpect(jsonPath("$.items[0].injuryLocations").isEmpty());
    }

    @Test
    void incidentAndFollowUpKeepEachExamsLocationsSeparate() throws Exception {
        var report = mvc.perform(post("/api/incidents/condition-reports").with(as(groom)).contentType("application/json")
                        .content(json.writeValueAsString(Map.of("horseId", horse.getId(), "description", "Đi không đều"))))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String incident = "/api/incidents/" + json.readTree(report.getContentAsByteArray()).get("id").asLong();
        assignMorningDuty(vet);
        mvc.perform(post(incident + "/acknowledge").with(as(vet))).andExpect(status().isOk());
        mvc.perform(post(incident + "/exam").with(as(vet)).contentType("application/json")
                        .content("""
                                {"diagnosis":"Cần theo dõi","symptoms":"Đi không đều","severity":"MODERATE",
                                 "injuryLocations":["Chân trước bên phải","Vai"],"followUpDate":"%s"}
                                """.formatted(TODAY)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.exam.healthStatus").value("INJURED"))
                .andExpect(jsonPath("$.exam.injuryLocation").value("Chân trước bên phải"))
                .andExpect(jsonPath("$.exam.injuryLocations").value(contains("Chân trước bên phải", "Vai")));
        mvc.perform(post(path("treatment-exams")).with(as(vet)).contentType("application/json")
                        .content("""
                                {"diagnosis":"Theo dõi tiếp","recovered":false,"severity":"MILD",
                                 "injuryLocation":"Vai","injuryLocations":["Vai","Cổ"],"followUpDate":"%s"}
                                """.formatted(FRIDAY)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.healthStatus").value("MONITORING"));
        reload();
        mvc.perform(get(path("treatment-exams")).with(as(vet)))
                .andExpect(jsonPath("$.items[0].injuryLocations").value(contains("Vai", "Cổ")));
        mvc.perform(get(path("medical-history")).with(as(vet)))
                .andExpect(jsonPath("$.items[1].injuryLocations").value(contains("Chân trước bên phải", "Vai")));
    }

    @Test
    void legacyRecordAndLegacyEditPreserveAdditionalLocations() throws Exception {
        var original = medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.FOLLOW_UP)
                .examDate(LocalDateTime.now()).severity(Severity.MILD).injuryLocation("Vai").build());
        String edit = "/api/medical-records/" + original.getId();
        reload();
        mvc.perform(get(path("treatment-exams")).with(as(vet)))
                .andExpect(jsonPath("$.items[0].injuryLocations").value(contains("Vai")));
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json")
                        .content("{\"injuryLocations\":[\"Vai\",\"Hông\",\"Đầu\"]}"))
                .andExpect(status().isOk());
        reload();
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json").content("{\"injuryLocation\":\"Móng\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.injuryLocations").value(contains("Móng", "Hông", "Đầu")));
        reload();
        mvc.perform(patch(edit).with(as(vet)).contentType("application/json").content("{\"injuryLocations\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void routineExamAcceptsSingleLocationAndRejectsInvalidLists() throws Exception {
        mvc.perform(post(path("routine-exams")).with(as(vet)).contentType("application/json")
                        .content("{\"healthStatus\":\"MONITORING\",\"weightKg\":480,\"injuryLocation\":\"Lưng\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.injuryLocations").value(contains("Lưng")));
        for (String invalid : List.of("[\"Vai\",\"Vai\"]", "[\"Vai\",\"Không có\"]", "[null]", "[\"  \"]")) {
            mvc.perform(post(path("routine-exams")).with(as(vet)).contentType("application/json")
                            .content("""
                                    {"healthStatus":"INJURED","weightKg":450,"injuryLocations":%s}
                                    """.formatted(invalid)))
                    .andExpect(status().isBadRequest());
        }
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.MONITORING);
        assertThat(medicalRecords.count()).isOne();
    }

    @Test
    void invalidTreatmentCombinationsDoNotCreateRecordsOrLocks() throws Exception {
        horse.setHealthStatus(HealthStatus.QUARANTINE);
        horse.setTreatmentFollowUp(true);
        for (String fields : List.of(
                "\"injuryLocations\":[\"Vai\"]",
                "\"severity\":\"SEVERE\",\"injuryLocations\":[]",
                "\"severity\":\"SEVERE\",\"injuryLocation\":\"Cổ\",\"injuryLocations\":[\"Vai\"]",
                "\"severity\":\"SEVERE\",\"injuryLocations\":[\"Vai\",\"Vai\"]")) {
            mvc.perform(post(path("treatment-exams")).with(as(vet)).contentType("application/json")
                            .content("{\"diagnosis\":\"Tái khám\",\"recovered\":false," + fields + "}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(path("treatment-exams")).with(as(vet)).contentType("application/json")
                        .content("{\"diagnosis\":\"Tái khám\",\"recovered\":true,\"injuryLocations\":[\"Vai\"]}"))
                .andExpect(status().isBadRequest());
        assertThat(medicalRecords.count()).isZero();
        assertThat(horse.isTrainingLocked()).isFalse();
    }
}
