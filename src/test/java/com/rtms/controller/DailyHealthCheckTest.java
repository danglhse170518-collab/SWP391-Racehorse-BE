package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.GroomCoverage;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import com.rtms.repository.GroomCoverageRepository;
import com.rtms.repository.IncidentRepository;
import com.rtms.service.DailyHealthCheckService;
import com.rtms.service.TrainingTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.junit.jupiter.api.AfterEach;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class DailyHealthCheckTest extends TrainingTestBase {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired DailyHealthCheckService daily;
    @Autowired IncidentRepository incidents;
    @Autowired com.rtms.service.EmergencyTrainingLockService emergency;
    @Autowired jakarta.persistence.EntityManager em;
    @Autowired GroomCoverageRepository coverage;
    @Autowired TestClock clock;

    @AfterEach
    void restoreClock() {
        clock.reset();
    }

    private RequestPostProcessor as(User user) {
        var me = auth(user);
        return authentication(new UsernamePasswordAuthenticationToken(me, null, me.authorities()));
    }

    private void moveTo(LocalDate day) {
        clock.moveTo(day);
    }

    private String path() {
        return "/api/horses/" + horse.getId() + "/daily-health-checks";
    }

    private String body(DailyHealthCheckService.Today task, int abnormal) throws Exception {
        var form = new HashMap<String, Object>();
        form.put("checkDate", task.checkDate());
        form.put("recordId", task.recordId());
        var items = new ArrayList<Map<String, String>>();
        for (String label : task.labels()) {
            items.add(Map.of("label", label, "finding", items.size() < abnormal ? "ABNORMAL" : "NORMAL"));
        }
        form.put("items", items);
        return json.writeValueAsString(form);
    }

    @Test
    void everyHorseIncludingSundayAndOnlyTheAssignedGroom() throws Exception {
        moveTo(SUNDAY);
        horse("DAILY02", "Nắng", 3, HealthStatus.ELIGIBLE);
        coverage.save(GroomCoverage.builder().horse(horse).primaryGroom(groom).substitute(otherGroom)
                .mode(CoverageMode.UNTIL_RETURN).startDate(SUNDAY).approvedBy(manager)
                .reason("Trực thay").createdAt(TODAY.atStartOfDay()).build());
        assertThat(daily.today(auth(groom))).hasSize(1);
        var task = daily.today(auth(otherGroom)).getFirst();
        assertThat(task.checkDate()).isEqualTo(SUNDAY);
        assertThat(task.labels()).hasSize(5);
        var payload = body(task, 0);
        for (var actor : List.of(groom, vet, owner)) {
            mvc.perform(post(path()).with(as(actor)).contentType("application/json").content(payload))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(path()).with(as(otherGroom)).contentType("application/json")
                        .content(payload.replace(SUNDAY.toString(), SATURDAY.toString())))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path()).with(as(otherGroom)).contentType("application/json").content(payload))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.incidentId").doesNotExist());
        mvc.perform(get("/api/groom-shifts/timetable").param("weekOf", SUNDAY.toString()).with(as(otherGroom)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days[6].tasks[?(@.type == 'OBSERVATION')].status",
                        org.hamcrest.Matchers.contains("DONE")));
        mvc.perform(get("/api/groom/daily-health-checks").with(as(otherGroom)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].completed.items.length()").value(5));
        mvc.perform(get(path()).with(as(user("another@vet.test", RoleCode.VETERINARIAN))))
                .andExpect(status().isForbidden());
    }

    @Test
    void emergencyLockDoesNotHideTheExistingAppointmentOrGroomInstructions() {
        var original = medicalRecords.save(com.rtms.entity.MedicalRecord.builder().horse(horse).vet(vet)
                .examType(ExamType.INCIDENT).examDate(TODAY.minusDays(1).atTime(10, 0))
                .diagnosis("Theo dõi").followUpDate(FRIDAY).groomChecklist(List.of("Vết sưng")).build());
        horse.setTreatmentFollowUp(true);
        emergency.place(horse.getId(), vet.getId(), "Khóa khẩn cấp");
        var task = daily.today(auth(groom)).getFirst();
        assertThat(task.recordId()).isEqualTo(original.getId());
        assertThat(task.labels()).contains("Vết sưng");
        assertThat(task.followUpDate()).isEqualTo(FRIDAY);
        assertThat(injuryChecks.week(horse.getId(), TODAY).clearance()).isNull();
    }

    @Test
    void incompleteOrStaleFormDoesNotOpenAnIncident() throws Exception {
        var task = daily.today(auth(groom)).getFirst();
        var payload = body(task, 1);
        long count = incidents.count();
        mvc.perform(post(path()).with(as(groom)).contentType("application/json")
                        .content(payload.replace("Vận động", "Hành vi")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path()).with(as(groom)).contentType("application/json")
                        .content(payload.replace(TODAY.toString(), THURSDAY.toString())))
                .andExpect(status().isBadRequest());
        assertThat(incidents.count()).isEqualTo(count);
        assertThat(daily.today(auth(groom)).getFirst().completed()).isNull();
    }

    @Test
    void abnormalResultsOpenOneIncidentEvenWithoutDutyVet() throws Exception {
        long count = incidents.count();
        var payload = body(daily.today(auth(groom)).getFirst(), 2);
        mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(payload))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.incidentId").isNumber());
        mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(payload))
                .andExpect(status().isConflict());
        assertThat(incidents.count()).isEqualTo(count + 1);
        assertThat(titlesOf(manager)).contains("Chưa có bác sĩ trực " + horse.getName());
        assertThat(horse.isTrainingLocked()).isFalse();
    }

    @Test
    void groomChecksContinueUntilActualExamThenNewItemsAndClearanceApply() throws Exception {
        assignMorningDuty(vet);
        var payload = body(daily.today(auth(groom)).getFirst(), 2);
        var saved = mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(payload))
                .andExpect(status().isCreated()).andReturn().getResponse();
        long incidentId = json.readTree(saved.getContentAsByteArray()).get("incidentId").asLong();
        var incident = incidents.findById(incidentId).orElseThrow();
        assertThat(incident.getDutyVet().getId()).isEqualTo(vet.getId());
        assertThat(incident.getDescription()).contains("Ăn uống", "Hành vi");
        var incidentPath = "/api/incidents/" + incidentId;
        mvc.perform(post(incidentPath + "/acknowledge").with(as(vet))).andExpect(status().isOk());
        String exam = """
                {"symptoms":"Đi chậm","diagnosis":"Đau chân","severity":"SEVERE","injuryLocation":"Chân trước",
                 "groomChecklist":["Sưng chân"],"followUpDate":"%s"}
                """.formatted(FRIDAY);
        mvc.perform(post(incidentPath + "/exam").with(as(vet)).contentType("application/json").content(exam))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.exam.groomChecklist[0]").value("Sưng chân"));
        assertThat(horse.isTrainingLocked()).isTrue();
        assertThat(daily.today(auth(groom)).getFirst().completed().items()).hasSize(5);
        var follow = "/api/horses/" + horse.getId() + "/treatment-exams";
        String recover = """
                {"diagnosis":"Đã hồi phục","recovered":true,"clearance":{"reason":"Đủ điều kiện tập",
                 "check":{"appetite":"NORMAL","behavior":"NORMAL","injurySite":"NORMAL",
                 "discomfort":"NORMAL","mobility":"NORMAL","decision":"READY_FOR_CLEARANCE","note":"Đã kiểm tra"}}}
                """;
        moveTo(THURSDAY);
        mvc.perform(post(follow).with(as(vet)).contentType("application/json").content(recover))
                .andExpect(status().isConflict());
        for (var day : List.of(THURSDAY, FRIDAY, SATURDAY, SUNDAY)) {
            moveTo(day);
            var task = daily.today(auth(groom)).getFirst();
            assertThat(task.labels()).hasSize(6).contains("Sưng chân");
            assertThat(task.followUpDate()).isEqualTo(FRIDAY);
            mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(body(task, 0)))
                    .andExpect(status().isCreated());
        }
        moveTo(MONDAY);
        String stale = body(daily.today(auth(groom)).getFirst(), 0);
        mvc.perform(post(follow).with(as(vet)).contentType("application/json")
                        .content("{\"diagnosis\":\"Theo dõi thêm\",\"recovered\":false}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(follow).with(as(vet)).contentType("application/json").content("""
                        {"diagnosis":"Theo dõi thêm","recovered":false,"followUpDate":"%s","groomChecklist":["Dáng đi"]}
                        """.formatted(MONDAY.plusDays(1))))
                .andExpect(status().isCreated());
        assertThat(horse.isTrainingLocked()).isTrue();
        mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(stale))
                .andExpect(status().isConflict());
        var updated = daily.today(auth(groom)).getFirst();
        assertThat(updated.labels()).contains("Dáng đi").doesNotContain("Sưng chân");
        mvc.perform(post(path()).with(as(groom)).contentType("application/json").content(body(updated, 0)))
                .andExpect(status().isCreated());
        em.flush();
        em.clear();
        horse = horses.findById(horse.getId()).orElseThrow();
        mvc.perform(get(path()).with(as(vet))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[1].items[5].label").value("Sưng chân"));
        moveTo(MONDAY.plusDays(1));
        mvc.perform(post(follow).with(as(vet)).contentType("application/json").content(recover))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.recovered").value(true));
        assertThat(horse.isTrainingLocked()).isFalse();
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.ELIGIBLE);
        assertThat(daily.today(auth(groom)).getFirst().labels()).hasSize(5);
        assertThat(locks.findByHorse_IdOrderByPlacedAtDescIdDesc(horse.getId()).getFirst().getRecoveryRecord())
                .isEqualTo(medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(horse.getId()).orElseThrow());
    }
}
