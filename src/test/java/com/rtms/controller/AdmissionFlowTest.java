package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.service.CloudinaryService;
import com.rtms.service.EmailService;
import com.rtms.support.EmailCodes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Main-flow 01: đăng ký chủ ngựa → hồ sơ ngựa → duyệt → khám → nhận vào chuồng. */
@SpringBootTest
@AutoConfigureMockMvc
class AdmissionFlowTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired com.rtms.repository.UserRepository users;
    @Autowired com.rtms.repository.VetShiftRepository shifts;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @MockitoBean EmailService emailService;
    @MockitoBean CloudinaryService cloudinary;

    @org.junit.jupiter.api.BeforeEach
    void fakeCloudinary() {
        org.mockito.Mockito.when(cloudinary.upload(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(false)))
                .thenAnswer(inv -> new CloudinaryService.Asset(
                        "https://res.cloudinary.com/test/raw/upload/doc-" + SEQ.incrementAndGet() + ".png",
                        "rtms/horses/documents/doc-" + SEQ.get(), "raw"));
        org.mockito.Mockito.when(cloudinary.open(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new org.springframework.core.io.ByteArrayResource(new byte[]{1, 2, 3}));
    }

    /** Ca tạo thêm cho ngày làm việc kế tiếp khi test chạy vào Chủ nhật. */
    private Long workdayShiftId;

    /** Lớp này không rollback: trả lại ca trực tạo cho hôm nay, kẻo test chạy sau (theo giờ thật) thấy một bác sĩ đang trực. */
    @org.junit.jupiter.api.AfterEach
    void removeTodaysShifts() {
        shifts.deleteAll(shifts.findAll().stream().filter(s -> LocalDate.now().equals(s.getShiftDate())).toList());
        if (workdayShiftId != null) shifts.deleteById(workdayShiftId);
        workdayShiftId = null;
    }

    // ------------------------------------------------------------------ helpers

    private String json(Object o) throws Exception {
        return json.writeValueAsString(o);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, Object payload) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (payload != null) req.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        return mvc.perform(req);
    }

    private String login(String email, String password) throws Exception {
        ResultActions r = call(post("/api/auth/login"), null, Map.of("email", email, "password", password))
                .andExpect(status().isOk());
        return body(r).get("accessToken").asText();
    }

    private static String uniqueChip() {
        return String.format("9%014d", System.nanoTime() % 100_000_000_000_000L);
    }

    /** Đăng ký + điền hồ sơ, trả về token chủ ngựa. */
    private String verifiedOwner(boolean withProfile) throws Exception {
        String email = "owner" + SEQ.incrementAndGet() + "@test.local";
        call(post("/api/auth/register"), null, Map.of("fullName", "Chủ ngựa " + SEQ.get(), "email", email,
                "phone", String.format("086%07d", SEQ.get()), "password", "Owner@123", "confirmPassword", "Owner@123"))
                .andExpect(status().isCreated());
        call(post("/api/auth/verify-email"), null, Map.of("email", email,
                "code", EmailCodes.lastCode(emailService, email))).andExpect(status().isOk());
        String token = login(email, "Owner@123");
        if (withProfile) {
            call(put("/api/owner/profile"), token, Map.of("address", "1 Lê Lợi, Q1, TP.HCM",
                    "citizenId", String.format("%012d", SEQ.get())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.complete").value(true));
        }
        return token;
    }

    private void uploadPhoto(String token, long horseId) throws Exception {
        org.mockito.Mockito.when(cloudinary.upload(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(new CloudinaryService.Asset("https://res.cloudinary.com/test/image/upload/h.png", "rtms/h", "image"));
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/horses/" + horseId + "/photo")
                        .file(new MockMultipartFile("file", "horse.png", "image/png", new byte[]{1}))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private Map<String, Object> dossier(String name, String chip) {
        return Map.of("name", name, "birthDate", "2021-03-15", "sex", "MALE", "color", "Nâu",
                "microchipId", chip, "registrationNo", "VN-" + chip.substring(Math.max(0, chip.length() - 5)),
                "sire", Map.of("name", "Thunder Bolt", "registrationNo", "EXT-001"));
    }

    private long createDossier(String token, String chip) throws Exception {
        return body(call(post("/api/admissions"), token, dossier("Gió Bắc", chip))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))).get("id").asLong();
    }

    @Test
    void admissionAgeAppliesToBothFormsAndPreviouslySavedDrafts() throws Exception {
        String owner = verifiedOwner(true);
        LocalDate today = LocalDate.now(com.rtms.config.ClockConfig.VIETNAM);
        var young = Map.of("name", "Ngựa con", "birthDate", today.minusMonths(17).toString(), "sex", "MALE");
        String message = "Ngựa phải đủ 18 tháng tuổi để đăng ký gia nhập câu lạc bộ.";
        for (String path : java.util.List.of("/api/admissions", "/api/horses")) {
            call(post(path), owner, young).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(message));
        }

        JsonNode draft = body(call(post("/api/admissions"), owner,
                Map.of("name", "Ngựa con", "birthDate", today.minusMonths(18).toString(), "sex", "MALE"))
                .andExpect(status().isCreated()));
        long horseId = draft.get("horse").get("id").asLong();
        String dossierPath = "/api/admissions/" + draft.get("id").asLong();
        String horsePath = "/api/horses/" + horseId;
        for (String path : java.util.List.of(dossierPath, horsePath)) {
            call(put(path), owner, young).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(message));
        }

        // Simulate a draft saved before the minimum age was introduced.
        jdbc.update("UPDATE horses SET birth_date = ? WHERE id = ?", today.minusMonths(17), horseId);
        for (String path : java.util.List.of(dossierPath, horsePath)) {
            call(post(path + "/submit"), owner, null).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(message));
        }
        jdbc.update("UPDATE horses SET birth_date = NULL WHERE id = ?", horseId);
        call(post(horsePath + "/submit"), owner, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vui lòng bổ sung ngày sinh của ngựa trước khi nộp hồ sơ."));
    }

    private void uploadPng(String token, long id) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "giay-to.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/admissions/" + id + "/documents").file(file)
                        .param("docType", "REGISTRATION_PAPER")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].docType").value("REGISTRATION_PAPER"));
    }

    // ------------------------------------------------------------------ tests

    @Test
    void ownerMustVerifyEmailBeforeLogIn() throws Exception {
        String email = "signup" + SEQ.incrementAndGet() + "@test.local";
        Map<String, String> reg = Map.of("fullName", "Nguyễn Văn A", "email", email, "phone", "0912345678",
                "password", "Owner@123", "confirmPassword", "Owner@123");
        call(post("/api/auth/register"), null, reg).andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        call(post("/api/auth/register"), null, reg).andExpect(status().isConflict());
        call(post("/api/auth/login"), null, Map.of("email", email, "password", "Owner@123"))
                .andExpect(status().isForbidden());

        String code = EmailCodes.lastCode(emailService, email);
        String wrong = code.equals("000000") ? "111111" : "000000";
        call(post("/api/auth/verify-email"), null, Map.of("email", email, "code", wrong))
                .andExpect(status().isBadRequest());
        call(post("/api/auth/resend-code"), null, Map.of("email", email))
                .andExpect(status().isTooManyRequests());
        call(post("/api/auth/verify-email"), null, Map.of("email", email, "code", code)).andExpect(status().isOk());
        call(post("/api/auth/verify-email"), null, Map.of("email", email, "code", code))
                .andExpect(status().isConflict());

        login(email, "Owner@123");
    }

    @Test
    void signUpValidatesInput() throws Exception {
        call(post("/api/auth/register"), null, Map.of("fullName", "", "email", "x", "phone", "123",
                "password", "short", "confirmPassword", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").value("Số điện thoại không đúng định dạng."))
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void fullAdmissionFlow() throws Exception {
        String owner = verifiedOwner(false);
        String chip = uniqueChip();
        long id = createDossier(owner, chip);

        long horseId = body(call(get("/api/admissions/" + id), owner, null))
                .get("horse").get("id").asLong();
        call(get("/api/horses/" + horseId), owner, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationStatus").value("DRAFT"));

        // Nộp khi chưa có hồ sơ cá nhân và chưa có giấy tờ
        call(post("/api/admissions/" + id + "/submit"), owner, null).andExpect(status().isBadRequest());
        call(put("/api/owner/profile"), owner, Map.of("address", "12 Nguyễn Huệ", "taxCode", "0312345678"))
                .andExpect(status().isOk());
        call(post("/api/admissions/" + id + "/submit"), owner, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vui lòng tải ảnh ngựa trước khi nộp hồ sơ."));
        uploadPhoto(owner, horseId);
        call(post("/api/admissions/" + id + "/submit"), owner, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Vui lòng tải lên ít nhất một ảnh giấy tờ của ngựa."));

        // BR-53: giống, bệnh sử chủ khai và các cuộc đua trước
        var full = new java.util.HashMap<String, Object>(dossier("Gió Bắc", chip));
        full.put("breed", "THOROUGHBRED");
        full.put("declaredMedicalHistory", "Từng viêm gân chân trước trái năm 2023");
        full.put("previousRaces", java.util.List.of(Map.of("raceName", "Cúp Phú Thọ", "raceDate", "2024-05-01",
                "racecourse", "Phú Thọ", "distanceM", 1600, "finishPosition", 2, "prizeAmount", 5000000)));
        call(put("/api/admissions/" + id), owner, full).andExpect(status().isOk())
                .andExpect(jsonPath("$.horse.breed").value("THOROUGHBRED"));
        call(put("/api/admissions/" + id), owner, Map.of("name", "Gió Bắc", "birthDate", "2021-03-15", "sex", "MALE",
                "previousRaces", java.util.List.of(Map.of("raceName", "X", "raceDate", "2099-01-01"))))
                .andExpect(status().isBadRequest());

        uploadPng(owner, id);
        String vet = login("vet@rtms.local", "Demo@123");
        String horseDocuments = "/api/horses/" + horseId + "/documents";
        call(get(horseDocuments), vet, null).andExpect(status().isForbidden());
        call(get("/api/admissions/commitment"), vet, null).andExpect(status().isForbidden());
        call(get("/api/admissions/commitment"), owner, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("1.0"))
                .andExpect(jsonPath("$.rows[0].owner").isNotEmpty())
                .andExpect(jsonPath("$.rows[0].club").isNotEmpty())
                .andExpect(jsonPath("$.buttonLabel").value("Đã đọc và xác nhận"));
        call(post("/api/admissions/" + id + "/submit"), owner, null).andExpect(status().isBadRequest());
        call(post("/api/admissions/" + id + "/submit"), owner, Map.of("confirmed", false, "version", "1.0"))
                .andExpect(status().isBadRequest());
        call(post("/api/admissions/" + id + "/submit"), owner, Map.of("confirmed", true, "version", "old"))
                .andExpect(status().isConflict());
        call(post("/api/admissions/" + id + "/submit"), owner, Map.of("confirmed", true, "version", "1.0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commitmentVersion").value("1.0"))
                .andExpect(jsonPath("$.commitmentConfirmedBy").isNumber())
                .andExpect(jsonPath("$.commitmentConfirmedAt").exists())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.horse.sire.external").value(true));
        call(get(horseDocuments), vet, null).andExpect(status().isForbidden());
        call(get("/api/admissions/" + id), vet, null).andExpect(status().isNotFound());

        // Đã nộp thì không sửa được
        call(put("/api/admissions/" + id), owner, dossier("Tên khác", chip)).andExpect(status().isConflict());

        String manager = login("admin@rtms.local", "Admin@123");
        // Quản lý seed phải đổi mật khẩu trước – dùng change-password để lấy token dùng được
        JsonNode changed = body(call(post("/api/auth/change-password"), manager, Map.of(
                "currentPassword", "Admin@123", "newPassword", "Admin@456", "confirmPassword", "Admin@456")));
        if (changed.has("accessToken")) manager = changed.get("accessToken").asText();
        else manager = login("admin@rtms.local", "Admin@456");

        String approvalPath = "/api/admissions/" + id + "/approve-dossier";
        call(post(approvalPath), owner, null).andExpect(status().isForbidden());
        call(post(approvalPath), manager, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.dossierApproved").value(true))
                .andExpect(jsonPath("$.papersChecked").value(false));
        call(post(approvalPath), manager, null).andExpect(status().isConflict());

        // Trả lại → chủ ngựa sửa → nộp lại, không dùng quyết định duyệt của lần trước.
        call(post("/api/admissions/" + id + "/return"), manager, Map.of("reason", "Ảnh giấy tờ bị mờ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED"));
        full.put("name", "Gió Bắc 2");
        call(put("/api/admissions/" + id), owner, full).andExpect(status().isOk());
        call(post("/api/admissions/" + id + "/submit"), owner, null).andExpect(status().isBadRequest());
        call(post("/api/admissions/" + id + "/submit"), owner, Map.of("confirmed", true, "version", "1.0"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dossierApproved").value(false));

        var onDuty = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        shifts.saveAndFlush(new com.rtms.entity.VetShift(onDuty, LocalDate.now(),
                com.rtms.entity.enums.ShiftType.MORNING));
        // Hẹn ngày đến hôm nay (Chủ nhật thì hẹn thứ Hai)
        LocalDate workday = com.rtms.support.Workdays.onOrAfter(LocalDate.now());
        if (!shifts.existsByVet_IdAndShiftDateAndShiftType(onDuty.getId(), workday, com.rtms.entity.enums.ShiftType.MORNING)) {
            workdayShiftId = shifts.saveAndFlush(new com.rtms.entity.VetShift(onDuty, workday,
                    com.rtms.entity.enums.ShiftType.MORNING)).getId();
        }
        var schedule = Map.of("arrivalDate", workday.toString(), "shiftType", "MORNING", "vetId", onDuty.getId());
        call(post("/api/admissions/" + id + "/schedule"), manager, schedule)
                .andExpect(status().isConflict());
        call(post("/api/admissions/" + id + "/wait"), manager, Map.of("queueReason", "NO_STALL"))
                .andExpect(status().isConflict());
        call(post(approvalPath), manager, null).andExpect(status().isOk());
        call(get("/api/admissions/" + id), manager, null)
                .andExpect(jsonPath("$.dossierApproved").value(true))
                .andExpect(jsonPath("$.papersChecked").value(false));
        call(post("/api/admissions/" + id + "/schedule"), manager, schedule)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.assignedVetId").value(onDuty.getId()));
        call(post("/api/admissions/" + id + "/reschedule"), manager, schedule)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedVetId").value(onDuty.getId()));
        // Ngựa đã đến hôm nay, kể cả khi lịch hẹn là thứ Hai.
        jdbc.update("update horse_admissions set arrival_date = ? where id = ?", LocalDate.now(), id);

        var vetDocuments = body(call(get(horseDocuments), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].source").value("ADMISSION"))
                .andExpect(jsonPath("$[0].admissionId").value(id)));
        call(get("/api/admissions/" + id), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.horse.declaredMedicalHistory").value("Từng viêm gân chân trước trái năm 2023"))
                .andExpect(jsonPath("$.horse.photoUrl").isNotEmpty())
                .andExpect(jsonPath("$.previousRaces[0].raceName").value("Cúp Phú Thọ"))
                .andExpect(jsonPath("$.previousRaces[0].finishPosition").value(2));
        call(get(vetDocuments.get(0).get("fileUrl").asText()), vet, null).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .bytes(new byte[]{1, 2, 3}));
        org.mockito.Mockito.verify(cloudinary).open(org.mockito.ArgumentMatchers.startsWith("https://res.cloudinary.com/test/"));

        call(post("/api/admissions/" + id + "/papers-check"), manager, Map.of("papersMatch", false))
                .andExpect(status().isBadRequest());
        // Microchip quét sai
        call(post("/api/admissions/" + id + "/papers-check"), manager,
                Map.of("scannedMicrochipId", "123456789012345", "papersMatch", true))
                .andExpect(status().isBadRequest());
        call(post("/api/admissions/" + id + "/papers-check"), manager, Map.of("papersMatch", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.papersChecked").value(true));
        call(post("/api/admissions/" + id + "/papers-check"), manager,
                Map.of("scannedMicrochipId", chip, "papersMatch", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papersChecked").value(true));

        // Chưa khám thì chưa nhận được
        JsonNode stalls = body(call(get("/api/stalls/available"), manager, null).andExpect(status().isOk()));
        int stallId = stalls.get(0).get("id").asInt();
        String stallCode = stalls.get(0).get("code").asText();
        call(post("/api/admissions/" + id + "/admit"), manager, Map.of("stallId", stallId))
                .andExpect(status().isBadRequest());

        String examQueue = "/api/admissions/exam-queue";
        String queueItem = "$.items[?(@.id == " + id + ")]";
        call(get(examQueue), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath(queueItem + ".examStage").value(org.hamcrest.Matchers.contains("WAITING_EXAM")));
        call(get(examQueue).param("stage", "WAITING_CONCLUSION"), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath(queueItem).isEmpty());
        call(post("/api/admissions/" + id + "/wait"), manager, Map.of("queueReason", "NO_STAFF"))
                .andExpect(status().isConflict());
        call(post("/api/admissions/" + id + "/exam"), vet, Map.of("diagnosis", "Khoẻ mạnh",
                "healthStatus", "ELIGIBLE", "fitForTraining", true, "weightKg", 480.5, "examFee", 500000,
                "heartRateBpm", 40, "respiratoryRate", 15, "temperatureC", 37.5,
                "lastVaccinationDate", "2024-08-31", "lastFarrierDate", "2024-11-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exam.admissionHealth.heartRateBpm").value(40))
                .andExpect(jsonPath("$.exam.healthStatus").value("ELIGIBLE"));
        String calendar = "/api/preventive-care?horseId=" + horseId;
        call(get(calendar), vet, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        call(get(examQueue).param("stage", "WAITING_EXAM"), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath(queueItem).isEmpty());
        call(get(examQueue).param("stage", "WAITING_CONCLUSION"), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath(queueItem + ".examStage").value(org.hamcrest.Matchers.contains("WAITING_CONCLUSION")));
        String history = "/api/horses/" + horseId + "/medical-history";
        call(get(history).param("weightsOnly", "true"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].examType").value("ADMISSION"))
                .andExpect(jsonPath("$.items[0].weightKg").value(480.5));
        call(get(history), manager, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));

        call(post("/api/admissions/" + id + "/admit"), manager, Map.of("stallId", stallId))
                .andExpect(status().isConflict());
        call(post("/api/admissions/" + id + "/exam-decision"), vet, Map.of("approvedForAdmission", true))
                .andExpect(status().isOk());
        call(get(examQueue), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath(queueItem).isEmpty());
        call(post("/api/admissions/" + id + "/wait"), manager, Map.of("queueReason", "NO_STAFF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_STALL"))
                .andExpect(jsonPath("$.queue.reason").value("NO_STAFF"))
                .andExpect(jsonPath("$.exam.approvedForAdmission").value(true))
                .andExpect(jsonPath("$.reservedStall.id").isNumber());
        call(post("/api/horses/" + horseId + "/approve"), manager, Map.of("stallId", stallId))
                .andExpect(status().isOk());
        call(get("/api/admissions/" + id), manager, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ADMITTED"))
                .andExpect(jsonPath("$.horse.lifeStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.horse.stallCode").value(stallCode))
                .andExpect(jsonPath("$.horse.admittedAt").value(LocalDate.now().toString()));
        var schedules = body(call(get(calendar), vet, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("FARRIER"))
                .andExpect(jsonPath("$[0].dueDate").value("2024-12-13"))
                .andExpect(jsonPath("$[1].dueDate").value("2025-02-28"))
                .andExpect(jsonPath("$[1].overdue").value(true)));
        LocalDate vaccinated = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        var complete = call(post("/api/preventive-care/" + schedules.get(1).get("id").asLong() + "/complete"), vet, null);
        if (vaccinated.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) {
            complete.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Chủ nhật chỉ trực cấp cứu, không tiêm phòng."));
        } else {
            complete.andExpect(status().isOk()).andExpect(jsonPath("$.nextScheduleId").isNumber());
            call(get(calendar), vet, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$[2].dueDate").value(
                            com.rtms.support.Workdays.onOrAfter(vaccinated.plusMonths(6)).toString()));
        }
        call(get("/api/horses/" + horseId), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.trainingLocked").value(false))
                .andExpect(jsonPath("$.stallCode").value(stallCode))
                .andExpect(jsonPath("$.stableAreaName").isNotEmpty())
                .andExpect(jsonPath("$.ownerName").isNotEmpty())
                .andExpect(jsonPath("$.sire.external").value(true));

        // Ô chuồng đã có ngựa không còn trong danh sách trống
        JsonNode after = body(call(get("/api/stalls/available"), manager, null));
        after.forEach(s -> assertThat(s.get("id").asInt()).isNotEqualTo(stallId));
        JsonNode modernAvailable = body(call(get("/api/horses/available-stalls"), manager, null));
        modernAvailable.forEach(s -> assertThat(s.get("id").asInt()).isNotEqualTo(stallId));
        call(get("/api/horses/" + horseId), owner, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationStatus").value("APPROVED"))
                .andExpect(jsonPath("$.stallId").value(stallId));
        call(post("/api/admissions/" + id + "/admit"), manager, Map.of("stallId", stallId))
                .andExpect(status().isConflict());

        // Chủ ngựa nhận được thông báo
        JsonNode unread = body(call(get("/api/notifications/unread-count"), owner, null));
        assertThat(unread.get("count").asLong()).isGreaterThanOrEqualTo(3);

        // Ngựa chưa gắn chip vẫn qua được bước đối chiếu sau khi quản lý kiểm tra giấy tờ.
        JsonNode unchippedDossier = body(call(post("/api/admissions"), owner,
                Map.of("name", "Mây", "sex", "FEMALE", "birthDate", "2022-04-01"))
                .andExpect(status().isCreated()));
        long unchipped = unchippedDossier.get("id").asLong();
        uploadPhoto(owner, unchippedDossier.get("horse").get("id").asLong());
        uploadPng(owner, unchipped);
        String path = "/api/admissions/" + unchipped;
        call(post(path + "/submit"), owner, Map.of("confirmed", true, "version", "1.0")).andExpect(status().isOk());
        call(post(path + "/approve-dossier"), manager, null).andExpect(status().isOk());
        call(post(path + "/schedule"), manager, Map.of("arrivalDate", workday.toString(), "shiftType", "MORNING"))
                .andExpect(status().isOk());
        jdbc.update("update horse_admissions set arrival_date = ? where id = ?", LocalDate.now(), unchipped);
        call(post(path + "/papers-check"), manager, Map.of("papersMatch", true, "scannedMicrochipId", chip))
                .andExpect(status().isBadRequest());
        call(post(path + "/papers-check"), manager, Map.of("papersMatch", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.papersChecked").value(true));
    }

    @Test
    void ownersSeeOnlyTheirOwnDossiersAndCannotUseManagerApis() throws Exception {
        String ownerA = verifiedOwner(true);
        String ownerB = verifiedOwner(true);
        long id = createDossier(ownerA, uniqueChip());

        call(get("/api/admissions/" + id), ownerB, null).andExpect(status().isNotFound());
        call(put("/api/admissions/" + id), ownerB, dossier("X", uniqueChip())).andExpect(status().isNotFound());
        call(get("/api/admissions"), ownerA, null).andExpect(status().isForbidden());
        call(post("/api/admissions/" + id + "/schedule"), ownerA, Map.of("arrivalDate", LocalDate.now().toString(), "shiftType", "MORNING"))
                .andExpect(status().isForbidden());
    }

    @Test
    void horseRules() throws Exception {
        String owner = verifiedOwner(true);
        String chip = uniqueChip();
        long id = createDossier(owner, chip);
        JsonNode created = body(call(get("/api/admissions/" + id), owner, null));
        long horseId = created.get("horse").get("id").asLong();
        assertThat(created.get("horse").get("code").asText()).matches("HR-[0-9]{4,}");

        // Trùng microchip
        call(post("/api/admissions"), owner, dossier("Trùng chip", chip)).andExpect(status().isConflict());

        // Mẹ phải là ngựa cái: chọn ngựa đực đã có làm mẹ
        Map<String, Object> badDam = new java.util.HashMap<>(dossier("Con", uniqueChip()));
        badDam.put("dam", Map.of("horseId", horseId));
        call(post("/api/admissions"), owner, badDam)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ngựa mẹ phải là ngựa cái."));

        // Ngựa không thể là bố của chính nó
        Map<String, Object> self = new java.util.HashMap<>(dossier("Gió Bắc", chip));
        self.put("sire", Map.of("horseId", horseId));
        call(put("/api/admissions/" + id), owner, self)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ngựa không thể là tổ tiên của chính nó."));

        // Ngày sinh tương lai, microchip sai định dạng
        Map<String, Object> bad = new java.util.HashMap<>(dossier("X", "12345"));
        bad.put("birthDate", LocalDate.now().plusDays(1).toString());
        call(post("/api/admissions"), owner, bad)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.microchipId").exists())
                .andExpect(jsonPath("$.errors.birthDate").exists());

        // File không phải PDF/JPG/PNG
        MockMultipartFile txt = new MockMultipartFile("file", "note.txt", "text/plain", new byte[]{1});
        mvc.perform(multipart("/api/admissions/" + id + "/documents").file(txt)
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Chỉ nhận file PDF, JPG hoặc PNG."));
    }
}
