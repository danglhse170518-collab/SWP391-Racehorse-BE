package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.AuthUser;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.RoutineExamRound;
import com.rtms.entity.VetShift;
import com.rtms.entity.enums.ShiftType;
import com.rtms.repository.RoutineExamRoundRepository;
import com.rtms.repository.VetShiftRepository;
import com.rtms.entity.Stall;
import com.rtms.entity.StableArea;
import com.rtms.entity.User;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.CloudinaryService;
import com.rtms.service.RoutineExamScheduleService;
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
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
    @Autowired
    HorseRepository horses;
    @Autowired
    MedicalRecordRepository medicalRecords;
    @Autowired
    StallRepository stalls;
    @Autowired
    StableAreaRepository stableAreas;
    @Autowired
    RoutineExamScheduleService routineSchedule;
    @Autowired RoutineExamRoundRepository rounds;
    @Autowired VetShiftRepository shifts;
    @Autowired com.rtms.service.PreventiveCareService preventiveCare;
    @Autowired com.rtms.repository.PreventiveCareRepository careItems;
    @Autowired com.rtms.repository.NotificationRepository notifications;

    private Long ownerId;

    private Long ownerId() {
        if (ownerId == null) {
            ownerId = users.saveAndFlush(User.builder()
                    .fullName("Test owner")
                    .email("horse-tests-owner@rtms.local")
                    .role(roles.findByCode(RoleCode.HORSE_OWNER).orElseThrow())
                    .passwordHash("unused")
                    .active(true)
                    .emailVerified(true)
                    .mustChangePassword(false)
                    .build()).getId();
        }
        return ownerId;
    }

    @Autowired
    com.rtms.repository.HorseAdmissionRepository admissions;

    @Test
    void dashboardIsManagerOnlyAndLimitsPreviewsWithoutLosingTotals() throws Exception {
        var manager = as(RoleCode.CLUB_MANAGER, 1L);
        String base = "/api/manager/dashboard/";
        for (String part : java.util.List.of("totals", "stalls", "admissions")) {
            mvc.perform(get(base + part).with(as(RoleCode.HORSE_OWNER, ownerId())))
                    .andExpect(status().isForbidden());
        }
        var horse = horses.saveAndFlush(Horse.builder().name("Dashboard").sex(HorseSex.MALE)
                .owner(users.getReferenceById(ownerId())).lifeStatus(LifeStatus.ACTIVE).build());
        for (int i = 0; i < 4; i++) {
            admissions.saveAndFlush(com.rtms.entity.HorseAdmission.builder().horse(horse)
                    .status(com.rtms.entity.enums.AdmissionStatus.SUBMITTED)
                    .submittedAt(java.time.LocalDateTime.of(2026, 1, 1, 8, i)).build());
        }
        mvc.perform(get(base + "totals").with(manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeHorses").value(Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.accounts").value(users.count() - 1));
        mvc.perform(get(base + "stalls").with(manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$").isMap());
        mvc.perform(get(base + "admissions").with(manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].total").value(4))
                .andExpect(jsonPath("$[0].horseName").value("Dashboard"));
    }
    @MockitoBean
    CloudinaryService cloudinary;

    private RequestPostProcessor as(RoleCode role, Long id) {
        var u = new AuthUser(id, "test@local", role, Set.of(), false, "test", Instant.now().plusSeconds(600));
        return authentication(new UsernamePasswordAuthenticationToken(u, null, u.authorities()));
    }

    @Test
    void clinicalDemoLoadsWithoutExposingClinicalApis() throws Exception {
        mvc.perform(get("/horse-workflow.html")).andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("/veterinary-care.js")));
        mvc.perform(get("/veterinary-care.js")).andExpect(status().isOk());
        mvc.perform(get("/api/treatment/health-map")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/treatment/health-map").with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/treatment/health-map").with(as(RoleCode.HEAD_TRAINER, 1L)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/incidents/reportable-horses").with(as(RoleCode.GROOM, 999999L)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void horseApiRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/horses")).andExpect(status().isUnauthorized());
    }

    @Test
    void managerCreatesAndEditsDraftForAnOwnerWithoutChangingOwnership() throws Exception {
        long managerId = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow().getId();
        var manager = as(RoleCode.CLUB_MANAGER, managerId);
        String body = mvc.perform(post("/api/horses").with(manager)
                        .contentType("application/json")
                        .content("{\"name\":\"Managed draft\",\"sex\":\"MALE\",\"ownerId\":" + ownerId() + "}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ownerId").value(ownerId()))
                .andReturn().getResponse().getContentAsString();
        long id = new ObjectMapper().readTree(body).get("id").asLong();
        String path = "/api/horses/" + id;
        mvc.perform(put(path).with(manager).contentType("application/json")
                        .content("{\"name\":\"Updated draft\",\"sex\":\"MALE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ownerId").value(ownerId()));
        mvc.perform(put(path).with(manager).contentType("application/json")
                        .content("{\"name\":\"Invalid transfer\",\"sex\":\"MALE\",\"ownerId\":9999}"))
                .andExpect(status().isConflict());
        mvc.perform(get(path + "/medical-history").with(as(RoleCode.HORSE_OWNER, 9999L)))
                .andExpect(status().isForbidden());
        horses.findById(id).orElseThrow().setRegistrationStatus(com.rtms.entity.enums.HorseRegistrationStatus.SUBMITTED);
        mvc.perform(put(path).with(manager).contentType("application/json")
                        .content("{\"name\":\"In review\",\"sex\":\"MALE\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void injuryEditLocksOnlyOnSevereAndLateNotesPreserveHistory() throws Exception {
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var actor = as(RoleCode.VETERINARIAN, vet.getId());
        var horse = horses.saveAndFlush(Horse.builder().name("Theo dõi").sex(HorseSex.MALE)
                .owner(users.getReferenceById(ownerId())).lifeStatus(LifeStatus.ACTIVE).vet(vet)
                .treatmentFollowUp(true).build());
        String base = "/api/horses/" + horse.getId();
        var saved = mvc.perform(post(base + "/treatment-exams").with(actor).contentType("application/json")
                        .content("""
                            {"diagnosis":"Đau chân","severity":"MILD","injuryLocation":"Chân trước","recovered":false,"followUpDate":"%s"}
                            """.formatted(com.rtms.support.Workdays.onOrAfter(java.time.LocalDate.now().plusDays(2)))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.healthStatus").value("MONITORING")).andReturn();
        var recordId = new ObjectMapper().readTree(saved.getResponse().getContentAsString()).get("id").asLong();
        String path = "/api/medical-records/" + recordId;
        mvc.perform(get(base + "/training-lock").with(actor)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(patch(path).with(as(RoleCode.VETERINARIAN, 9999L)).contentType("application/json")
                .content("{\"severity\":\"SEVERE\"}")).andExpect(status().isForbidden());
        mvc.perform(patch(path).with(actor).contentType("application/json").content("{\"severity\":\"SEVERE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.healthStatus").value("INJURED"));
        mvc.perform(get(base + "/training-lock").with(actor)).andExpect(jsonPath("$[0].medicalRecordId").value(recordId));
        var record = medicalRecords.findById(recordId).orElseThrow();
        record.setExamDate(LocalDateTime.now().minusHours(24));
        medicalRecords.flush();
        mvc.perform(patch(path).with(actor).contentType("application/json").content("{\"diagnosis\":\"Thay đổi\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post(path + "/notes").with(as(RoleCode.HORSE_OWNER, ownerId())).contentType("application/json")
                .content("{\"note\":\"Ghi chú\"}")).andExpect(status().isForbidden());
        mvc.perform(post(path + "/notes").with(actor).contentType("application/json").content("{\"note\":\"Ghi chú\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.notes[0].id").isNumber());
        mvc.perform(get(base + "/medical-history").with(as(RoleCode.HORSE_OWNER, ownerId())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].diagnosis").value("Đau chân"))
                .andExpect(jsonPath("$.items[0].notes[0].note").value("Ghi chú"));
    }

    @Test
    void treatmentRemainsOpenUntilVetRecordsRecovery() throws Exception {
        long vetId = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow().getId();
        var vet = as(RoleCode.VETERINARIAN, vetId);
        Horse horse = horses.saveAndFlush(Horse.builder().vet(users.getReferenceById(vetId)).name("Treatment horse").sex(HorseSex.MALE)
                .lifeStatus(LifeStatus.ACTIVE).build());
        String base = "/api/horses/" + horse.getId();
        String entry = "$.items[?(@.id == " + horse.getId() + ")]";
        mvc.perform(post(base + "/routine-exams").with(vet).contentType("application/json")
                        .content("{\"healthStatus\":\"INJURED\",\"weightKg\":480}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/treatment/queue").with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath(entry).isNotEmpty());
        mvc.perform(get("/api/horses").param("status", "ACTIVE").param("healthStatus", "INJURED").with(vet))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[*].id", Matchers.hasItem(horse.getId().intValue())));
        mvc.perform(get("/api/horses").param("status", "ACTIVE").param("healthStatus", "ELIGIBLE").with(vet))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[*].id",
                        Matchers.not(Matchers.hasItem(horse.getId().intValue()))));
        mvc.perform(post(base + "/routine-exams").with(vet).contentType("application/json")
                        .content("{\"healthStatus\":\"ELIGIBLE\",\"weightKg\":480}"))
                .andExpect(status().isConflict());
        String path = base + "/treatment-exams";
        String recovery = "{\"diagnosis\":\"Tái khám đã hồi phục\",\"recovered\":true}";
        mvc.perform(post(path).with(as(RoleCode.HORSE_OWNER, ownerId())).contentType("application/json").content(recovery))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).with(vet).contentType("application/json").content("""
                {"diagnosis":"Cần theo dõi","prescription":"Đơn do bác sĩ nhập","treatmentPlan":"Tái khám",
                "recovered":false,"symptoms":"Đi khập khiễng","injuryLocation":"Chân trước",
                "severity":"MODERATE","followUpDate":"%s"}
                """.formatted(com.rtms.support.Workdays.onOrAfter(java.time.LocalDate.now().plusDays(3)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.prescription").value("Đơn do bác sĩ nhập"))
                .andExpect(jsonPath("$.symptoms").value("Đi khập khiễng"));
        mvc.perform(get(base + "/medical-history").with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].injuryLocation").value("Chân trước"))
                .andExpect(jsonPath("$.items[0].severity").value("MODERATE"))
                .andExpect(jsonPath("$.items[0].followUpDate").value(com.rtms.support.Workdays.onOrAfter(java.time.LocalDate.now().plusDays(3)).toString()));
        mvc.perform(get("/api/treatment/queue").with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath(entry).isNotEmpty());
        mvc.perform(post(path).with(vet).contentType("application/json").content(recovery))
                .andExpect(status().isConflict());
        // Simulate the appointment becoming overdue before recording recovery.
        var previous = medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(horse.getId()).orElseThrow();
        previous.setExamDate(LocalDateTime.now().minusDays(4));
        previous.setFollowUpDate(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1));
        mvc.perform(post(path).with(vet).contentType("application/json").content(recovery))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.healthStatus").value("ELIGIBLE"));
        mvc.perform(get("/api/treatment/queue").with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath(entry).isEmpty());
        mvc.perform(get(path).with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].healthStatus").value("ELIGIBLE"));
        mvc.perform(get(base + "/medical-history").with(vet)).andExpect(status().isOk());
        mvc.perform(post(path).with(vet).contentType("application/json").content(recovery))
                .andExpect(status().isConflict());
    }

    @Test
    void scheduledExamSendsOneReminderAndCompletesOnlyAfterSaving() throws Exception {
        long vetId = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow().getId();
        var vet = as(RoleCode.VETERINARIAN, vetId);
        var area = stableAreas.save(StableArea.builder().name("Khu kiểm tra lịch").build());
        var monday = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).with(DayOfWeek.MONDAY);
        shifts.save(new VetShift(users.getReferenceById(vetId), monday, ShiftType.MORNING));
        rounds.save(new RoutineExamRound(area, monday, ShiftType.MORNING));
        var stall = stalls.save(Stall.builder().code("KS-01").area(area).build());
        Horse horse = horses.saveAndFlush(Horse.builder().name("Ngựa có lịch").sex(HorseSex.MALE)
                .lifeStatus(LifeStatus.ACTIVE).stall(stall).build());
        String schedulePath = "/api/routine-exams/schedule";
        String entry = "$.items[?(@.horseId == " + horse.getId() + ")]";
        mvc.perform(get(schedulePath).with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath(entry + ".stallCode").value(Matchers.hasItem("KS-01")));
        mvc.perform(get(schedulePath).with(as(RoleCode.HORSE_OWNER, ownerId()))).andExpect(status().isForbidden());
        routineSchedule.sendDueReminders(monday.minusDays(1));
        routineSchedule.sendDueReminders(monday.minusDays(1));
        String link = "/horse-workflow.html?routineDate=" + monday + "&areaId=" + area.getId() + "&shiftType=MORNING";
        mvc.perform(get("/api/routine-exams/reminders").with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.link == '" + link + "')]").value(Matchers.hasSize(1)));

        String path = "/api/horses/" + horse.getId() + "/routine-exams";
        String exam = """
                {"healthStatus":"INJURED","weightKg":481,"note":"Kiểm tra chân","scheduledFor":"%s","stallId":%d}
                """;
        mvc.perform(post(path).with(vet).contentType("application/json")
                        .content(exam.formatted(monday, stall.getId() + 10000)))
                .andExpect(status().isConflict());
        mvc.perform(post(path).with(vet).contentType("application/json")
                        .content(exam.formatted(monday, stall.getId())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.healthStatus").value("INJURED"))
                .andExpect(jsonPath("$.note").value("Kiểm tra chân"));
        mvc.perform(get(schedulePath).with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath(entry + ".status").value(Matchers.hasItem("COMPLETED")));
        mvc.perform(post(path).with(vet).contentType("application/json")
                        .content(exam.formatted(monday, stall.getId())))
                .andExpect(status().isConflict());
    }

    @Test
    void vetCanListFarmHorsesAndRecordRoutineChecksSeparatelyFromAdmission() throws Exception {
        long vetId = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow().getId();
        var vet = as(RoleCode.VETERINARIAN, vetId);
        Horse active = horses.saveAndFlush(Horse.builder().name("Farm checklist horse").sex(HorseSex.MALE)
                .lifeStatus(LifeStatus.ACTIVE).build());
        long pendingId = create();
        medicalRecords.saveAndFlush(MedicalRecord.builder().horse(active).vet(users.getReferenceById(vetId))
                .examDate(LocalDateTime.now()).diagnosis("Admission").build());
        String path = "/api/horses/" + active.getId() + "/routine-exams";
        String exam = "{\"healthStatus\":\"MONITORING\",\"weightKg\":480.5,\"note\":\"Follow up\"}";
        mvc.perform(get("/api/horses").param("status", "ACTIVE").with(vet))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", Matchers.hasItem(active.getId().intValue())))
                .andExpect(jsonPath("$.items[*].id", Matchers.not(Matchers.hasItem((int) pendingId))));
        mvc.perform(post(path).with(as(RoleCode.HORSE_OWNER, ownerId())).contentType("application/json").content(exam))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/horses/" + pendingId + "/routine-exams").with(vet)
                        .contentType("application/json").content(exam))
                .andExpect(status().isConflict());
        mvc.perform(post(path).with(vet).contentType("application/json").content("{\"healthStatus\":\"MONITORING\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).with(vet).contentType("application/json").content(exam))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.weightKg").value(480.5));
        mvc.perform(get(path).with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].note").value("Follow up"));
        mvc.perform(get("/api/horses/" + active.getId()).with(vet)).andExpect(status().isOk())
                .andExpect(jsonPath("$.healthStatus").value("MONITORING"))
                .andExpect(jsonPath("$.weightKg").value(480.5));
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
        var owner = as(RoleCode.HORSE_OWNER, ownerId());
        mvc.perform(get("/api/horses/" + id).with(owner)).andExpect(status().isOk());
        mvc.perform(put("/api/horses/" + id)
                        .with(owner)
                        .contentType("application/json")
                        .content("{\"name\":\"Storm\",\"sex\":\"MALE\",\"external\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Storm"));
        mvc.perform(get("/api/horses").param("search", "Storm").with(owner))
                .andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(delete("/api/horses/" + id).with(owner))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/horses/" + id).with(owner))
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
        String path = "/api/horses/" + id;
        var owner = as(RoleCode.HORSE_OWNER, ownerId());
        var manager = as(RoleCode.CLUB_MANAGER, 1L);
        when(cloudinary.upload(any(), eq(true)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/photo.jpg", "photo", "image"));
        mvc.perform(multipart(HttpMethod.PUT, path + "/photo")
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .with(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.photoUrl").value("https://res.cloudinary.com/test/photo.jpg"));
        when(cloudinary.upload(any(), eq(false)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/paper.pdf", "paper.pdf", "raw"));
        mvc.perform(multipart(path + "/documents")
                        .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", new byte[]{1}))
                        .param("docType", "OWNERSHIP_PROOF")
                        .with(owner))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.docType").value("OWNERSHIP_PROOF"));
        var listing = mvc.perform(get(path + "/documents").with(owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andReturn();
        var fileUrl = new ObjectMapper()
                .readTree(listing.getResponse().getContentAsString()).get(0).get("fileUrl").asText();
        when(cloudinary.open("https://res.cloudinary.com/test/paper.pdf"))
                .thenReturn(new org.springframework.core.io.ByteArrayResource(new byte[]{1}));
        mvc.perform(get(fileUrl).with(owner))
                .andExpect(status().isOk()).andExpect(content().bytes(new byte[]{1}));
        mvc.perform(get(fileUrl).with(as(RoleCode.VETERINARIAN, 9999L)))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path + "/documents/999999").with(owner))
                .andExpect(status().isNotFound());

        for (String privatePath : List.of(path, path + "/review", path + "/documents", fileUrl,
                path + "/medical-history")) {
            mvc.perform(get(privatePath).with(manager)).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/horses").param("search", "Thunder").with(manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/horses").param("registrationStatus", "DRAFT").with(manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        horses.findById(id).orElseThrow().setRegistrationStatus(HorseRegistrationStatus.SUBMITTED);
        mvc.perform(get("/api/horses").param("search", "Thunder").with(manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get(path).with(manager)).andExpect(status().isOk());
        mvc.perform(get(path + "/documents").with(manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(fileUrl).with(manager))
                .andExpect(status().isOk()).andExpect(content().bytes(new byte[]{1}));
        mvc.perform(get(path + "/medical-history").with(manager)).andExpect(status().isOk());
    }
    @Test
    void managerCanSetUpStallsAndMoveHorseWhilePreservingHistory() throws Exception {
        long managerId = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow().getId();
        var manager = as(RoleCode.CLUB_MANAGER, managerId);
        var json = new ObjectMapper();
        var area = mvc.perform(post("/api/stable-areas").with(manager).contentType("application/json")
                        .content("{\"name\":\"Khu kiểm thử xếp ô\",\"quarantine\":false}"))
                .andExpect(status().isCreated()).andReturn();
        int areaId = json.readTree(area.getResponse().getContentAsString()).path("id").asInt();
        int[] stallIds = new int[2];
        for (int i = 0; i < stallIds.length; i++) {
            var result = mvc.perform(post("/api/stalls").with(manager).contentType("application/json")
                            .content(json.writeValueAsString(java.util.Map.of("code", "MOVE-0" + i, "areaId", areaId))))
                    .andExpect(status().isCreated()).andReturn();
            stallIds[i] = json.readTree(result.getResponse().getContentAsString()).path("id").asInt();
        }
        var horse = horses.saveAndFlush(Horse.builder().name("Ngựa chuyển ô").code("HR-MOVE")
                .sex(HorseSex.MALE).lifeStatus(LifeStatus.ACTIVE).owner(users.getReferenceById(ownerId())).build());
        String placements = "/api/horses/" + horse.getId() + "/stall-assignments";
        var owner = as(RoleCode.HORSE_OWNER, ownerId());
        mvc.perform(get("/api/stalls").with(owner)).andExpect(status().isForbidden());
        mvc.perform(post(placements).with(owner).contentType("application/json")
                        .content(json.writeValueAsString(java.util.Map.of("stallId", stallIds[0], "reason", "Xếp ô"))))
                .andExpect(status().isForbidden());
        for (int id : stallIds) {
            mvc.perform(post(placements).with(manager).contentType("application/json")
                            .content(json.writeValueAsString(java.util.Map.of("stallId", id, "reason", "Xếp ô"))))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.stallId").value(id));
        }
        mvc.perform(get(placements).with(manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stallId").value(stallIds[1]))
                .andExpect(jsonPath("$[1].movedOutAt").isNotEmpty());
        mvc.perform(get("/api/stalls").with(manager).param("areaId", String.valueOf(areaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$[1].status").value("OCCUPIED"))
                .andExpect(jsonPath("$[1].horse.id").value(horse.getId()));
        mvc.perform(patch("/api/stalls/" + stallIds[1] + "/status").with(manager)
                        .contentType("application/json").content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().isConflict());
        mvc.perform(patch("/api/stalls/" + stallIds[0] + "/status").with(manager)
                        .contentType("application/json").content("{\"status\":\"MAINTENANCE\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(placements).with(manager).contentType("application/json")
                        .content(json.writeValueAsString(java.util.Map.of("stallId", stallIds[0], "reason", "Thử chuyển"))))
                .andExpect(status().isConflict());
    }

    @Test
    void vetMustEditOrCancelAnExistingVaccinationOrDeworming() throws Exception {
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var actor = as(RoleCode.VETERINARIAN, vet.getId());
        var horse = horses.saveAndFlush(Horse.builder().name("Ngựa kiểm tra lịch").code("HR-DUP")
                .sex(HorseSex.MALE).lifeStatus(LifeStatus.ACTIVE).vet(vet).build());
        var due = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        var json = new ObjectMapper();
        String path = "/api/preventive-care";
        for (String type : java.util.List.of("VACCINATION", "DEWORMING")) {
            var body = json.writeValueAsString(java.util.Map.of("horseId", horse.getId(), "type", type,
                    "schedule", java.util.Map.of("dueDate", due.toString())));
            var created = mvc.perform(post(path).with(actor).contentType("application/json").content(body))
                    .andExpect(status().isCreated()).andReturn();
            var id = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();
            mvc.perform(post(path).with(actor).contentType("application/json")
                    .content(body.replace(due.toString(), due.plusWeeks(2).toString()))).andExpect(status().isConflict());
            mvc.perform(put(path + "/" + id).with(actor).contentType("application/json")
                    .content(json.writeValueAsString(java.util.Map.of("dueDate", due.plusWeeks(1).toString()))))
                    .andExpect(status().isOk());
            careItems.findById(id).orElseThrow().setDueDate(due.minusWeeks(2));
            mvc.perform(post(path).with(actor).contentType("application/json").content(body)).andExpect(status().isConflict());
            mvc.perform(post(path + "/" + id + "/cancel").with(actor)).andExpect(status().isOk());
            mvc.perform(post(path).with(actor).contentType("application/json").content(body)).andExpect(status().isCreated());
        }
    }

    @Test
    void preventiveCareRemindsOnceAndCompletionSchedulesNextVisit() throws Exception {
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var actor = as(RoleCode.VETERINARIAN, vet.getId());
        var horse = horses.saveAndFlush(Horse.builder().name("Ngựa lịch dự phòng").code("HR-PREV")
                .sex(HorseSex.MALE).lifeStatus(LifeStatus.ACTIVE).vet(vet).build());
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var due = today.plusDays(3).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY));
        var json = new ObjectMapper();
        var payload = java.util.Map.of("horseId", horse.getId(), "type", "VACCINATION",
                "schedule", java.util.Map.of("dueDate", due.toString(), "repeatEveryDays", 90));
        mvc.perform(post("/api/preventive-care").with(as(RoleCode.HORSE_OWNER, ownerId()))
                        .contentType("application/json").content(json.writeValueAsString(payload)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/preventive-care").with(actor).contentType("application/json")
                        .content(json.writeValueAsString(payload).replace(due.toString(), due.minusDays(1).toString())))
                .andExpect(status().isBadRequest());
        var created = mvc.perform(post("/api/preventive-care").with(actor).contentType("application/json")
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SCHEDULED")).andReturn();
        long id = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        preventiveCare.sendReminders(due.minusDays(8));
        String link = "/vet/preventive-care/" + id;
        org.assertj.core.api.Assertions.assertThat(notifications.existsByUser_IdAndLink(vet.getId(), link)).isFalse();
        preventiveCare.sendReminders(due.minusDays(7));
        preventiveCare.sendReminders(due.minusDays(7));
        org.assertj.core.api.Assertions.assertThat(notifications.findByUser_IdAndLinkStartingWithOrderByIdDesc(
                vet.getId(), link, org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
        preventiveCare.sendReminders(due.minusDays(1));
        preventiveCare.sendReminders(due.minusDays(1));
        org.assertj.core.api.Assertions.assertThat(notifications.findByUser_IdAndLinkStartingWithOrderByIdDesc(
                vet.getId(), link, org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements()).isEqualTo(2);
        String complete = "/api/preventive-care/" + id + "/complete";
        mvc.perform(post(complete).with(actor)).andExpect(status().isConflict());
        careItems.findById(id).orElseThrow().setDueDate(today.minusDays(1));
        if (today.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) {
            mvc.perform(post(complete).with(actor)).andExpect(status().isBadRequest());
            return;
        }
        var next = today.plusDays(90);
        if (next.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) next = next.plusDays(1);
        mvc.perform(post(complete).with(actor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.nextScheduleId").isNumber());
        mvc.perform(post(complete).with(actor)).andExpect(status().isConflict());
        mvc.perform(get("/api/preventive-care").with(actor).param("horseId", horse.getId().toString()).param("status", "SCHEDULED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("VACCINATION"))
                .andExpect(jsonPath("$[0].dueDate").value(next.toString()));
    }

}
