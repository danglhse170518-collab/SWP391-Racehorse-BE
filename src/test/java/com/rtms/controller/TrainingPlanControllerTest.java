package com.rtms.controller;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API giáo án: quyền theo vai trò và định dạng lỗi (400/401/403/404). */
class TrainingPlanControllerTest extends TrainingControllerTestBase {

    private final LocalDate today = TODAY;

    private Map<String, Object> planBody(TrainingPhase phase) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("horseId", horse.getId());
        body.put("templateId", template(phase).getId());
        body.put("startDate", today.toString());
        body.put("endDate", today.plusDays(28).toString());
        body.put("goal", "Sức bền");
        return body;
    }

    private Long createPlan() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, today, today.plusDays(28));
        return plan.getId();
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/training-templates")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/training-plans")).andExpect(status().isUnauthorized());
    }

    @Test
    void templatesAreForTrainerVetAndManagerOnly() throws Exception {
        mvc.perform(get("/api/training-templates").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9)).andExpect(jsonPath("$[0].servicePackage").exists());
        mvc.perform(get("/api/training-templates").with(as(vet))).andExpect(status().isOk());
        mvc.perform(get("/api/training-templates").with(as(manager))).andExpect(status().isOk());
        mvc.perform(get("/api/training-templates").with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(get("/api/training-templates").with(as(owner))).andExpect(status().isForbidden());
    }

    @Test
    void onlyTheResponsibleHeadTrainerCreatesPlans() throws Exception {
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.phase").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.templateName").value("Nền tảng - Nâng cao")).andExpect(jsonPath("$.horseId").value(horse.getId()));

        mvc.perform(withBody(post("/api/training-plans").with(as(otherTrainer)), planBody(TrainingPhase.BUILD)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").exists());
        mvc.perform(withBody(post("/api/training-plans").with(as(vet)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isForbidden());
        mvc.perform(withBody(post("/api/training-plans").with(as(manager)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidBodyReturnsFieldErrorsInVietnamese() throws Exception {
        Map<String, Object> body = planBody(TrainingPhase.BASE);
        body.remove("horseId");
        body.put("goal", "x".repeat(501));
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.horseId").value("Vui lòng chọn ngựa."))
                .andExpect(jsonPath("$.errors.goal").exists());
    }

    @Test
    void injuredHorseGives400WithAReadableMessage() throws Exception {
        horse.setHealthStatus(HealthStatus.INJURED);
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Chấn thương")));
    }

    @Test
    void overlappingPlanGives409() throws Exception {
        createPlan();
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), planBody(TrainingPhase.BUILD)))
                .andExpect(status().isConflict());
    }

    @Test
    void listIsPagedAndOwnerMustPickAHorse() throws Exception {
        createPlan();
        mvc.perform(get("/api/training-plans").with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get("/api/training-plans").param("horseId", horse.getId().toString()).with(as(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/training-plans").with(as(owner))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/training-plans").with(as(groom))).andExpect(status().isForbidden());
    }

    @Test
    void detailIsVisibleToOwnerOfTheHorseButNotToAStranger() throws Exception {
        Long id = createPlan();
        mvc.perform(get("/api/training-plans/{id}", id).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.sessions").isArray());
        var stranger = user("owner2@flow2.test", com.rtms.entity.enums.RoleCode.HORSE_OWNER);
        mvc.perform(get("/api/training-plans/{id}", id).with(as(stranger))).andExpect(status().isForbidden());
        mvc.perform(get("/api/training-plans/{id}", 99999).with(as(trainer))).andExpect(status().isNotFound());
    }

    @Test
    void closeIsForTheTrainerOrTheManager() throws Exception {
        Long id = createPlan();
        mvc.perform(put("/api/training-plans/{id}/close", id).with(as(groom))).andExpect(status().isForbidden());
        mvc.perform(put("/api/training-plans/{id}/close", id).with(as(otherTrainer))).andExpect(status().isForbidden());
        mvc.perform(put("/api/training-plans/{id}/close", id).with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        mvc.perform(put("/api/training-plans/{id}/close", id).with(as(trainer))).andExpect(status().isBadRequest());
    }

    @Test
    void horsePackageIsReturnedRawOnUncoveredHorsesTrainerHorsesAndPlans() throws Exception {
        // ngựa chưa ghi gói: trả null để FE hiện "Chưa rõ gói" (luật vẫn coi là Nâng cao)
        horse.setServicePackage(null);
        horses.saveAndFlush(horse);
        String pick = "$[?(@.horseId == " + horse.getId() + ")]";
        mvc.perform(get("/api/training-plans/uncovered-horses").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath(pick + ".servicePackage").value(org.hamcrest.Matchers.contains((Object) null)))
                .andExpect(jsonPath(pick + ".servicePackageLabel").value(org.hamcrest.Matchers.contains((Object) null)));
        mvc.perform(get("/api/horses?search=" + horse.getCode()).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].servicePackage").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.horseServicePackage").value(org.hamcrest.Matchers.nullValue()));

        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.BASIC);
        horses.saveAndFlush(horse);
        mvc.perform(get("/api/horses?search=" + horse.getCode()).with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].servicePackage").value("BASIC"))
                .andExpect(jsonPath("$.items[0].servicePackageLabel").value("Gói cơ bản"));
    }

    @Test
    void uncoveredHorsesEndpointListsHorsesWithoutAPlan() throws Exception {
        mvc.perform(get("/api/training-plans/uncovered-horses").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.horseId == " + horse.getId() + ")]").exists());
        createPlan();
        mvc.perform(get("/api/training-plans/uncovered-horses").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.horseId == " + horse.getId() + ")]").isEmpty());
        mvc.perform(get("/api/training-plans/uncovered-horses").with(as(groom))).andExpect(status().isForbidden());
    }

    @Test
    void planStartingInThePastGives400AndStartingTodayGives201() throws Exception {
        Map<String, Object> past = planBody(TrainingPhase.BASE);
        past.put("startDate", today.minusDays(1).toString());
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), past))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        mvc.perform(withBody(post("/api/training-plans").with(as(trainer)), planBody(TrainingPhase.BASE)))
                .andExpect(status().isCreated());
    }
}
