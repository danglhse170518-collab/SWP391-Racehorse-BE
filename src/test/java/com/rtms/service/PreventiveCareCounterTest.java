package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.Horse;
import com.rtms.entity.Notification;
import com.rtms.entity.PreventiveCare.Status;
import com.rtms.entity.PreventiveCare.Type;
import com.rtms.entity.PreventiveCareTemplate.Vaccine;
import com.rtms.entity.User;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.exception.ApiException;
import com.rtms.service.PreventiveCareService.View;
import com.rtms.service.PreventiveCareTemplateService.TemplateRequest;
import com.rtms.service.PreventiveCareTemplateService.VaccineRequest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class PreventiveCareCounterTest extends TrainingTestBase {
    private static final String API = "/api/preventive-care";
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final VaccineRequest TWO_DOSES = new VaccineRequest(Vaccine.TETANUS, 6, 2, 28, 360);
    @Autowired PreventiveCareService care;
    @Autowired PreventiveCareTemplateService settings;
    @Autowired EntityManager em;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private RequestPostProcessor as(User user) {
        var me = auth(user);
        return authentication(new UsernamePasswordAuthenticationToken(me, null, me.authorities()));
    }

    private boolean admit(Horse h, LocalDate date) {
        h.setAdmittedAt(date);
        return care.scheduleFromAdmission(h);
    }

    private List<View> pending(Horse h) {
        return care.list(h.getId(), Status.SCHEDULED);
    }

    private View next(View current, int expectedDays) {
        assertThat(current.nextIntervalDays()).isEqualTo(expectedDays);
        var completed = care.complete(current.id(), vet.getId());
        assertThat(completed.daysRemaining()).isNull();
        var next = pending(horse).stream().filter(i -> i.id().equals(completed.nextScheduleId())).findFirst().orElseThrow();
        LocalDate date = completed.completedAt().toLocalDate().plusDays(expectedDays);
        assertThat(next.nominalDueDate()).isEqualTo(date);
        assertThat(next.dueDate()).isEqualTo(date.getDayOfWeek() == DayOfWeek.SUNDAY ? date.minusDays(1) : date);
        assertThat(next.templateId()).isEqualTo(current.templateId());
        assertThat(next.vaccine()).isEqualTo(current.vaccine());
        return next;
    }

    @Test
    void templateIsVetOnlyAndRejectsAmbiguousOrInvalidRules() throws Exception {
        var rule = Map.of("vaccine", "RABIES", "firstAfterDays", 12, "primaryDoses", 1, "boosterEveryDays", 200);
        var payload = json.writeValueAsString(Map.of("dewormingEveryDays", 60, "vaccines", List.of(rule)));
        mvc.perform(get(API + "/monitoring").with(as(manager))).andExpect(status().isForbidden());
        mvc.perform(get(API + "/template").with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(put(API + "/template").with(as(manager)).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
        mvc.perform(put(API + "/template").with(as(vet)).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.templateId").isNumber())
                .andExpect(jsonPath("$.createdBy").value(vet.getId()))
                .andExpect(jsonPath("$.hoofEveryDays").value(1));
        for (var bad : List.of(Map.of("dewormingEveryDays", 0, "vaccines", List.of()),
                Map.of("dewormingEveryDays", 20, "vaccines", List.of(rule, rule)),
                Map.of("dewormingEveryDays", 20, "vaccines", List.of(new VaccineRequest(Vaccine.EHV_1_4, 4, 3, null, 40))),
                Map.of("dewormingEveryDays", 20, "vaccines", List.of(new VaccineRequest(Vaccine.EQUINE_FLU, -1, 1, null, 40))),
                Map.of("dewormingEveryDays", 20, "vaccines", List.of(new VaccineRequest(Vaccine.EQUINE_FLU, 10, 0, null, 0))))) {
            mvc.perform(put(API + "/template").with(as(vet)).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(bad))).andExpect(status().isBadRequest());
        }
        em.flush();
        em.clear();
        mvc.perform(get(API + "/template").with(as(vet))).andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.availableVaccines.length()").value(5))
                .andExpect(jsonPath("$.vaccines[*].vaccine").value(contains("RABIES")))
                .andExpect(jsonPath("$.dewormingEveryDays").value(60));
    }

    @Test
    void dosesAndDewormingKeepAdmissionVersionAndUseActualCompletionDate() {
        var first = settings.save(new TemplateRequest(13, List.of(TWO_DOSES,
                new VaccineRequest(Vaccine.RABIES, 20, 1, null, 270))), vet.getId());
        assertThat(admit(horse, MONDAY)).isTrue();
        var newer = settings.save(new TemplateRequest(100, List.of()), vet.getId());
        Horse second = horse("HF2002", "Mây", 4, HealthStatus.ELIGIBLE);
        admit(second, MONDAY);
        em.flush();
        em.clear();

        var original = pending(horse);
        assertThat(original).extracting(View::type)
                .containsExactly(Type.FARRIER, Type.VACCINATION, Type.DEWORMING, Type.VACCINATION);
        assertThat(original.get(1).nominalDueDate()).isEqualTo(MONDAY.plusDays(6));
        assertThat(original.get(1).dueDate()).isEqualTo(MONDAY.plusDays(5));
        assertThat(original.get(1).vaccineName()).isEqualTo("Uốn ván");
        assertThat(original.get(1).templateId()).isEqualTo(first.templateId());
        assertThat(original.get(2).dueDate()).isEqualTo(MONDAY.plusDays(12));
        assertThat(pending(second)).extracting(View::type).containsExactly(Type.FARRIER, Type.DEWORMING);
        assertThat(pending(second).get(1).templateId()).isEqualTo(newer.templateId());
        assertThat(pending(second).get(1).nominalDueDate()).isEqualTo(MONDAY.plusDays(100));

        View dose2 = next(original.get(1), 28);
        assertThat(dose2.doseNumber()).isEqualTo(2);
        assertThat(dose2.primaryDoses()).isEqualTo(2);
        assertThat(dose2.booster()).isFalse();
        View booster = next(dose2, 360);
        assertThat(booster.booster()).isTrue();
        assertThat(next(booster, 360).doseNumber()).isEqualTo(4);
        assertThat(next(original.get(3), 270).booster()).isTrue();
        assertThat(next(original.get(2), 13).doseNumber()).isNull();
        assertThatThrownBy(() -> care.complete(dose2.id(), vet.getId())).isInstanceOf(ApiException.class);
    }

    @Test
    void noTemplateStillCreatesDailyHoofChecksEvenOnSundayAndAfterMissedChecks() {
        assertThat(settings.current().configured()).isFalse();
        assertThat(admit(horse, MONDAY.plusDays(5))).isFalse();
        var previous = horse("HF2002", "Cũ", 4, HealthStatus.ELIGIBLE);
        previous.setAdmittedAt(MONDAY.minusDays(100));
        settings.save(new TemplateRequest(90, List.of(TWO_DOSES)), vet.getId());
        care.ensureHoofChecks(MONDAY.plusDays(6));
        care.ensureHoofChecks(MONDAY.plusDays(6));
        assertThat(pending(horse)).allMatch(View::dailyHoof).extracting(View::dueDate)
                .containsExactly(MONDAY.plusDays(5), MONDAY.plusDays(6));
        var sunday = pending(horse).get(1);
        assertThat(care.complete(sunday.id(), vet.getId()).nextScheduleId()).isNull();
        care.ensureHoofChecks(sunday.dueDate());
        care.ensureHoofChecks(MONDAY.plusWeeks(1));
        assertThat(pending(horse)).extracting(View::dueDate).containsExactly(MONDAY.plusDays(5), MONDAY.plusWeeks(1));
        assertThat(pending(previous)).isEmpty();
        horse.setDeleted(true);
        care.ensureHoofChecks(MONDAY.plusDays(8));
        horse.setDeleted(false);
        assertThat(pending(horse)).hasSize(2);
    }

    @Test
    void boardGroupsResidentsWithAndWithoutSchedulesAndShowsSignedDays() throws Exception {
        var today = LocalDate.now(PreventiveCareService.ZONE);
        settings.save(new TemplateRequest(90, List.of(TWO_DOSES)), vet.getId());
        admit(horse, today.minusDays(2));
        horse("HF2002", "Mây", 4, HealthStatus.ELIGIBLE);
        horse("HF2003", "Nắng", 4, HealthStatus.ELIGIBLE);
        horse("HF2004", "Khác", 4, HealthStatus.ELIGIBLE).getStall().setActive(false);
        String area = "$.areas[?(@.areaName == 'Khu F2')]";
        mvc.perform(get(API + "/monitoring").with(as(vet))).andExpect(status().isOk())
                .andExpect(jsonPath("$.today").value(today.toString()))
                .andExpect(jsonPath(area + ".horseCount").value(contains(3)))
                .andExpect(jsonPath(area + ".horses[*].horseCode").value(contains("HF2001", "HF2002", "HF2003")))
                .andExpect(jsonPath(area + ".horses[*].scheduledCount").value(contains(3, 0, 0)))
                .andExpect(jsonPath(area + ".horses[*].overdueCount").value(contains(1, 0, 0)))
                .andExpect(jsonPath(area + ".horses[0].daysSinceAdmission").value(contains(2)))
                .andExpect(jsonPath(area + ".horses[0].daysRemaining").value(contains(-2)));
        mvc.perform(get(API).with(as(vet)).param("horseId", horse.getId().toString()).param("status", "SCHEDULED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].daysRemaining").value(-2))
                .andExpect(jsonPath("$[0].overdue").value(true))
                .andExpect(jsonPath("$[1].vaccine").value("TETANUS"));
    }

    @Test
    void reschedulingPreservesTheRuleAndPreventsOverrideOfDailyChecks() throws Exception {
        LocalDate today = LocalDate.now(PreventiveCareService.ZONE);
        LocalDate sunday = today.plusDays(10).with(TemporalAdjusters.next(DayOfWeek.SUNDAY));
        settings.save(new TemplateRequest(30, List.of(TWO_DOSES)), vet.getId());
        admit(horse, today);
        var hoof = pending(horse).getFirst();
        var dose = pending(horse).get(1);
        String date = json.writeValueAsString(Map.of("dueDate", sunday.toString()));
        mvc.perform(put(API + "/" + hoof.id()).with(as(vet)).contentType(MediaType.APPLICATION_JSON).content(date))
                .andExpect(status().isBadRequest());
        mvc.perform(put(API + "/" + dose.id()).with(as(vet)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("dueDate", sunday.toString(), "repeatEveryDays", 12))))
                .andExpect(status().isBadRequest());
        mvc.perform(put(API + "/" + dose.id()).with(as(vet)).contentType(MediaType.APPLICATION_JSON).content(date))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dueDate").value(sunday.minusDays(1).toString()))
                .andExpect(jsonPath("$.nominalDueDate").value(sunday.toString()));
        next(dose, 28);
    }

    @Test
    void reminderIdentifiesTheDoseAndFollowsAdjustedDueDateOnce() {
        settings.save(new TemplateRequest(90, List.of(TWO_DOSES)), vet.getId());
        admit(horse, MONDAY);
        care.sendReminders(MONDAY.plusDays(4));
        care.sendReminders(MONDAY.plusDays(4));
        var messages = notifications.findByUser_IdOrderByIdDesc(vet.getId(), PageRequest.of(0, 10));
        assertThat(messages.stream().map(Notification::getContent).filter(s -> s.contains("Uốn ván")).toList())
                .singleElement().asString().contains("mũi 1", MONDAY.plusDays(5).toString());
    }
}
