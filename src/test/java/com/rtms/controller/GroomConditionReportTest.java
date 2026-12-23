package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.User;
import com.rtms.repository.IncidentRepository;
import com.rtms.entity.enums.*;
import com.rtms.service.TrainingTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class GroomConditionReportTest extends TrainingTestBase {
    private static final String REPORT = "/api/incidents/condition-reports";
    private static final String INBOX = "/api/incidents/notifications";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentRepository incidents;

    private RequestPostProcessor as(User user) {
        var principal = auth(user);
        return authentication(new UsernamePasswordAuthenticationToken(principal, null, principal.authorities()));
    }

    private String report(String description) throws Exception {
        return json.writeValueAsString(Map.of("horseId", horse.getId(), "description", description));
    }

    private long submit() throws Exception {
        var response = mvc.perform(post(REPORT).with(as(groom)).contentType("application/json")
                        .content(report("Đi không đều, cần bác sĩ kiểm tra")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.type").value("OTHER")).andExpect(jsonPath("$.photos").isEmpty())
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("id").asLong();
    }

    @Test
    void noDutyVetRoutesReportToManagerOnly() throws Exception {
        var otherVet = user("other@vet.test", RoleCode.VETERINARIAN);
        mvc.perform(post(REPORT).with(as(owner)).contentType("application/json").content(report("A")))
                .andExpect(status().isForbidden());
        mvc.perform(post(REPORT).with(as(otherGroom)).contentType("application/json").content(report("A")))
                .andExpect(status().isForbidden());
        mvc.perform(post(REPORT).with(as(groom)).contentType("application/json").content(report("  ")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(REPORT).with(as(groom)).contentType("application/json").content(report("a".repeat(1001))))
                .andExpect(status().isBadRequest());
        submit();
        mvc.perform(get(INBOX).with(as(vet))).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(INBOX).with(as(otherVet))).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(titlesOf(manager)).contains("Chưa có bác sĩ trực " + horse.getName());
        mvc.perform(get(INBOX).with(as(owner))).andExpect(status().isForbidden());
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.ELIGIBLE);
        assertThat(horse.isTrainingLocked()).isFalse();
    }

    @Test
    void reportStillSavedAndManagerAlertedWhenNoActiveVetCanReceiveIt() throws Exception {
        // Từ f2d3ee3 không còn chặn 409: báo cáo vẫn lưu, Club Manager được báo chưa có bác sĩ trực.
        users.findByRole_CodeAndActiveTrue(RoleCode.VETERINARIAN).forEach(v -> v.setActive(false));
        mvc.perform(post(REPORT).with(as(groom)).contentType("application/json").content(report("Bỏ ăn")))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/incidents").with(as(groom)).param("horseId", horse.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void urgentLongReportDoesNotBroadcastWithoutDutyVet() throws Exception {
        var another = user("second@vet.test", RoleCode.VETERINARIAN);
        horse.setVet(null);
        String description = "🐎".repeat(500);
        mvc.perform(post(REPORT).with(as(groom)).contentType("application/json")
                        .content(json.writeValueAsString(Map.of("horseId", horse.getId(), "incidentType", "FEVER",
                                "description", description))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.urgent").value(true))
                .andExpect(jsonPath("$.description").value(description));
        notifications.flush();
        assertThat(titlesOf(vet)).isEmpty();
        assertThat(titlesOf(another)).isEmpty();
    }

    @Test
    void doctorReceivesReportExaminesAndWarnsGroomWithOptionalLock() throws Exception {
        var day = LocalDate.now().plusDays(2);
        var plan = plan(horse, TrainingPhase.BASE, day, day.plusDays(7));
        var training = session(plan, day, null, 1200, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        String path = "/api/incidents/" + submit();
        String exam = """
                {"symptoms":"Đi không đều","diagnosis":"Kết luận riêng","healthStatus":"MONITORING",
                 "severity":"MILD","injuryLocations":["Chân trước","Lưng"],"placeLock":true,"lockReason":"%%s","careWarning":"Báo lại nếu tình trạng thay đổi","followUpDate":"%s"}
                """.formatted(FRIDAY);
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content(exam.formatted("Lý do")))
                .andExpect(status().isConflict());
        assignMorningDuty(vet);
        mvc.perform(post(path + "/acknowledge").with(as(vet))).andExpect(status().isOk());
        mvc.perform(get(INBOX).with(as(vet))).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content(exam.formatted("   ")))
                .andExpect(status().isBadRequest());
        assertThat(horse.isTrainingLocked()).isFalse();
        assertThat(medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(horse.getId())).isEmpty();
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content(exam.formatted("Cần nghỉ tập")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.lock.canceledSessions").value(1))
                .andExpect(jsonPath("$.exam.healthStatus").value("MONITORING"));
        assertThat(training.getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(training.getCancelReason()).isEqualTo("Cần nghỉ tập");
        mvc.perform(get(path).with(as(groom))).andExpect(jsonPath("$.status").value("CLOSED"));
        var inbox = mvc.perform(get(INBOX).with(as(groom))).andExpect(jsonPath("$.totalItems").value(2))
                .andReturn().getResponse();
        var latest = json.readTree(inbox.getContentAsByteArray()).at("/items/0");
        assertThat(latest.get("content").asText()).contains("Mở chi tiết sự cố")
                .doesNotContain("Kết luận riêng", "Cần nghỉ tập", "Báo lại");
        mvc.perform(post("/api/notifications/" + latest.get("id").asLong() + "/read").with(as(groom)))
                .andExpect(status().isOk());
        mvc.perform(get(INBOX).with(as(groom))).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get(path).with(as(groom))).andExpect(status().isOk())
                .andExpect(jsonPath("$.handlingNote").doesNotExist())
                .andExpect(jsonPath("$.groomExam", org.hamcrest.Matchers.aMapWithSize(3)))
                .andExpect(jsonPath("$.groomExam.diagnosis").value("Kết luận riêng"))
                .andExpect(jsonPath("$.groomExam.injuryLocations[0]").value("Chân trước"))
                .andExpect(jsonPath("$.groomExam.injuryLocations[1]").value("Lưng"))
                .andExpect(jsonPath("$.groomExam.careWarning").value("Báo lại nếu tình trạng thay đổi"));
        mvc.perform(get(path).with(as(otherGroom))).andExpect(status().isNotFound());
    }

    @Test
    void legacyWarningStaysWithItsIncidentAfterAnotherExam() throws Exception {
        long id = submit();
        var incident = incidents.findById(id).orElseThrow();
        incident.setStatus(IncidentStatus.CLOSED);
        incident.setHandlingNote("Đã khám và lập bệnh án số 1. Tình trạng: Theo dõi. Đã khóa tập. Lý do: riêng."
                + " Lưu ý của bác sĩ: Báo khi có thay đổi");
        medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(TODAY.atTime(8, 0)).incidentId(id).diagnosis("Kết luận ban đầu").build());
        medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.FOLLOW_UP)
                .examDate(TODAY.atTime(9, 0)).diagnosis("Kết luận mới").build());
        mvc.perform(get("/api/incidents").with(as(groom)))
                .andExpect(jsonPath("$.items[0].handlingNote").doesNotExist())
                .andExpect(jsonPath("$.items[0].groomExam").doesNotExist());
        mvc.perform(get("/api/incidents/" + id).with(as(groom))).andExpect(status().isOk())
                .andExpect(jsonPath("$.handlingNote").doesNotExist())
                .andExpect(jsonPath("$.groomExam.diagnosis").value("Kết luận ban đầu"))
                .andExpect(jsonPath("$.groomExam.injuryLocations").isEmpty())
                .andExpect(jsonPath("$.groomExam.careWarning").value("Báo khi có thay đổi"));
    }

    @Test
    void initialExamRequiresFollowUpEvenWhenEligible() throws Exception {
        assignMorningDuty(vet);
        String path = "/api/incidents/" + submit();
        mvc.perform(post(path + "/acknowledge").with(as(vet))).andExpect(status().isOk());
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content("""
                {"symptoms":"Đi chậm","diagnosis":"Đã kiểm tra","healthStatus":"ELIGIBLE"}
                """)).andExpect(status().isBadRequest());
        mvc.perform(get(path).with(as(groom))).andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.groomExam").doesNotExist());
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content("""
                {"symptoms":"Đi chậm","diagnosis":"Đã kiểm tra","healthStatus":"ELIGIBLE","followUpDate":"%s"}
                """.formatted(FRIDAY))).andExpect(status().isCreated());
        assertThat(horse.getTreatmentFollowUp()).isTrue();
    }

    @Test
    void warningAloneDoesNotLockOrCancelTraining() throws Exception {
        var day = LocalDate.now().plusDays(2);
        var plan = plan(horse, TrainingPhase.BASE, day, day.plusDays(7));
        var training = session(plan, day, null, 1200, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        String path = "/api/incidents/" + submit();
        assignMorningDuty(vet);
        mvc.perform(post(path + "/acknowledge").with(as(vet))).andExpect(status().isOk());
        mvc.perform(post(path + "/exam").with(as(vet)).contentType("application/json").content("""
                {"symptoms":"Khác thường","diagnosis":"Theo dõi thêm","healthStatus":"MONITORING",
                 "placeLock":false,"careWarning":"Báo khi có thay đổi","followUpDate":"%s"}
                """.formatted(FRIDAY))).andExpect(status().isCreated()).andExpect(jsonPath("$.lock").doesNotExist());
        assertThat(horse.isTrainingLocked()).isFalse();
        assertThat(training.getStatus()).isEqualTo(SessionStatus.PLANNED);
        mvc.perform(get(path).with(as(groom))).andExpect(jsonPath("$.groomExam.careWarning")
                .value("Báo khi có thay đổi"));
    }
}
