package com.rtms.controller;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST/PUT /api/training-templates: quyền Head Trainer, kiểm tra giá trị (400), trùng tên và lệch version (409). */
class TrainingTemplateControllerTest extends TrainingControllerTestBase {

    private Map<String, Object> body(String name) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("servicePackage", "ADVANCED");
        b.put("name", name);
        b.put("minAgeYears", 2);
        b.put("sessionsPerWeek", 4);
        b.put("minDistanceM", 800);
        b.put("maxDistanceM", 1600);
        b.put("lightPct", 50);
        b.put("mediumPct", 40);
        b.put("heavyPct", 10);
        return b;
    }

    @Test
    void listCarriesVersionCreatorAndEditable() throws Exception {
        mvc.perform(get("/api/training-templates").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].version").value(0)).andExpect(jsonPath("$[0].editable").value(true))
                .andExpect(jsonPath("$[0].createdByName").doesNotExist());
        mvc.perform(get("/api/training-templates").with(as(vet))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].editable").value(false));
    }

    @Test
    void twoTemplatesMayShareAPhase() throws Exception {
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), body("Nền tảng nhẹ")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.createdByName").value(trainer.getFullName()))
                .andExpect(jsonPath("$.editable").value(true));
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), body("Nền tảng nặng")))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/training-templates").with(as(manager))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(11));
    }

    @Test
    void invalidValuesAreRefusedWithFieldMessages() throws Exception {
        Map<String, Object> b = body("Sai tổng");
        b.put("heavyPct", 20);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.percentSumValid").exists());

        b = body("Sai cự ly");
        b.put("minDistanceM", 1700);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.distanceRangeValid").exists());

        b = body("Cự ly ngoài khoảng");
        b.put("minDistanceM", 100);
        b.put("maxDistanceM", 6000);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.minDistanceM").exists()).andExpect(jsonPath("$.errors.maxDistanceM").exists());

        b = body("Tuổi và buổi");
        b.put("minAgeYears", 31);
        b.put("sessionsPerWeek", 0);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.minAgeYears").exists()).andExpect(jsonPath("$.errors.sessionsPerWeek").exists());
        b.put("sessionsPerWeek", 15);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sessionsPerWeek").exists());
    }

    @Test
    void createWithoutPhaseReturnsNullPhaseAndPackage() throws Exception {
        Map<String, Object> b = body("Không giai đoạn");
        b.put("recovery", true);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.phase").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.phaseName").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.servicePackage").value("ADVANCED"))
                .andExpect(jsonPath("$.servicePackageName").value("Gói nâng cao"))
                .andExpect(jsonPath("$.recovery").value(true));
    }

    @Test
    void createWithoutPackageIsRefused() throws Exception {
        Map<String, Object> b = body("Thiếu gói");
        b.remove("servicePackage");
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("gói")));
    }

    @Test
    void basicTemplateRefusesHeavyAndSessionsAboveCap() throws Exception {
        Map<String, Object> b = body("Cơ bản có Nặng");
        b.put("servicePackage", "BASIC");
        b.put("sessionsPerWeek", 3);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Nhẹ hoặc Vừa")));

        b = body("Cơ bản nhiều buổi");
        b.put("servicePackage", "BASIC");
        b.put("lightPct", 60);
        b.put("mediumPct", 40);
        b.put("heavyPct", 0);
        b.put("sessionsPerWeek", 4);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("tối đa 3 buổi")));
        b.put("sessionsPerWeek", 3);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.servicePackage").value("BASIC"));
    }

    @Test
    void advancedTemplateMayHaveNoHeavy() throws Exception {
        Map<String, Object> b = body("Nâng cao không Nặng");
        b.put("lightPct", 60);
        b.put("mediumPct", 40);
        b.put("heavyPct", 0);
        b.put("sessionsPerWeek", 6);
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), b)).andExpect(status().isCreated());
    }

    @Test
    void legacyTemplateGetsAPackageOnEditAndVersionAdvances() throws Exception {
        var legacy = template(com.rtms.entity.enums.TrainingPhase.BASE);
        legacy.setServicePackage(null);
        legacy.setPhase(com.rtms.entity.enums.TrainingPhase.BASE); // mẫu cũ còn giai đoạn
        templates.saveAndFlush(legacy);
        Integer id = legacy.getId();
        mvc.perform(get("/api/training-templates").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id==" + id + ")].servicePackage").value(org.hamcrest.Matchers.contains(
                        (Object) null)));
        Map<String, Object> b = body(legacy.getName());
        b.put("servicePackage", "BASIC");
        b.put("lightPct", 70);
        b.put("mediumPct", 30);
        b.put("heavyPct", 0);
        b.put("sessionsPerWeek", 3);
        b.put("version", templates.findById(id).orElseThrow().getVersion());
        long before = templates.findById(id).orElseThrow().getVersion();
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), b)).andExpect(status().isOk())
                .andExpect(jsonPath("$.servicePackage").value("BASIC")).andExpect(jsonPath("$.version").value(before + 1))
                // giai đoạn cũ của mẫu được giữ
                .andExpect(jsonPath("$.phase").value("BASE")).andExpect(jsonPath("$.phaseName").value("Nền tảng"));
    }

    @Test
    void editWithoutPackageKeepsCurrentPackage() throws Exception {
        Integer id = template(com.rtms.entity.enums.TrainingPhase.BASE).getId();
        Map<String, Object> b = body("Giữ gói");
        b.remove("servicePackage");
        b.put("version", 0);
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), b)).andExpect(status().isOk())
                .andExpect(jsonPath("$.servicePackage").value("ADVANCED"));
    }

    @Test
    void listFiltersByPackage() throws Exception {
        mvc.perform(get("/api/training-templates?servicePackage=BASIC").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4)).andExpect(jsonPath("$[*].servicePackage",
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("BASIC"))));
        mvc.perform(get("/api/training-templates?servicePackage=ADVANCED").with(as(trainer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5)).andExpect(jsonPath("$[*].servicePackage",
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("ADVANCED"))));
    }

    @Test
    void otherRolesCannotWrite() throws Exception {
        Integer id = template(com.rtms.entity.enums.TrainingPhase.BASE).getId();
        for (var u : new com.rtms.entity.User[]{manager, vet, groom, owner}) {
            mvc.perform(withBody(post("/api/training-templates").with(as(u)), body("Không được")))
                    .andExpect(status().isForbidden());
            Map<String, Object> b = body("Không được");
            b.put("version", 0);
            mvc.perform(withBody(put("/api/training-templates/" + id).with(as(u)), b)).andExpect(status().isForbidden());
        }
    }

    @Test
    void trainerRenamesAnInitialTemplateAndVersionAdvances() throws Exception {
        Integer id = template(com.rtms.entity.enums.TrainingPhase.BASE).getId();
        Map<String, Object> b = body("Nền tảng mới");
        b.put("version", 0);
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), b)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nền tảng mới")).andExpect(jsonPath("$.version").value(1));
        // giữ nguyên tên của chính nó thì không báo trùng
        b.put("version", 1);
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), b)).andExpect(status().isOk());
    }

    @Test
    void staleVersionAndDuplicateNameAreConflicts() throws Exception {
        Integer id = template(com.rtms.entity.enums.TrainingPhase.BASE).getId();
        Map<String, Object> b = body("Nền tảng khác");
        b.put("version", 5);
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), b)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEMPLATE_VERSION_CONFLICT"));

        Map<String, Object> dup = body("Tăng tải - Nâng cao"); // tên mẫu BUILD khởi tạo
        dup.put("version", 0);
        mvc.perform(withBody(put("/api/training-templates/" + id).with(as(trainer)), dup)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEMPLATE_NAME_TAKEN"));
        mvc.perform(withBody(post("/api/training-templates").with(as(trainer)), dup)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEMPLATE_NAME_TAKEN"));
    }
}
