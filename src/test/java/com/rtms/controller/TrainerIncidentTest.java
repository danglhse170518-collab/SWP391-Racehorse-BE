package com.rtms.controller;

import com.rtms.entity.Incident;
import com.rtms.entity.enums.*;
import com.rtms.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TrainerIncidentTest extends TrainingControllerTestBase {
    @Autowired IncidentRepository incidents;
    private static final String FEED = "/api/incidents/trainer-alerts";

    private Incident report() {
        assignMorningDuty(vet);
        return incidents.save(Incident.builder().horse(horse).reportedBy(groom).reportedAt(TODAY.atTime(9, 0))
                .incidentType(IncidentType.OTHER).description("Bất thường").dutyVet(vet).build());
    }

    @Test
    void onlyAssignedTrainerSeesConfirmedGroomReportAndGetsOneNotice() throws Exception {
        var r = report();
        mvc.perform(get(FEED).with(as(trainer))).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post("/api/incidents/{id}/acknowledge", r.getId()).with(as(vet))).andExpect(status().isOk());
        mvc.perform(get(FEED).with(as(trainer))).andExpect(jsonPath("$.items[0].id").value(r.getId()));
        mvc.perform(get(FEED).with(as(otherTrainer))).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(FEED).with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(withBody(post("/api/incidents/{id}/close", r.getId()).with(as(vet)), Map.of("note", "Đã khám")))
                .andExpect(status().isOk());
        mvc.perform(get(FEED).with(as(trainer)).param("status", "IN_PROGRESS")).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get(FEED).with(as(trainer))).andExpect(jsonPath("$.items[0].status").value("CLOSED"));
        assertThat(titlesOf(trainer)).hasSize(1);
        assertThat(titlesOf(otherTrainer)).isEmpty();
    }

    @Test
    void directClosureNotifiesTrainer() throws Exception {
        var r = report();
        mvc.perform(withBody(post("/api/incidents/{id}/close", r.getId()).with(as(vet)), Map.of("note", "Đã khám")))
                .andExpect(status().isOk());
        assertThat(titlesOf(trainer)).hasSize(1);
    }

    @Test
    void openLockRecordBlocksSimulationEvenWithoutHorseFlag() throws Exception {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusWeeks(2));
        var s = session(p, TODAY, java.time.LocalTime.of(7,0), 500, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        locks.save(com.rtms.entity.TrainingLock.builder().horse(horse).record(record(horse)).placedBy(vet)
                .placedAt(hoursAgo(1)).reason("Khóa").build());
        mvc.perform(post("/api/training-sessions/{id}/simulation/runs", s.getId()).with(as(trainer)))
                .andExpect(status().isConflict());
    }
}
