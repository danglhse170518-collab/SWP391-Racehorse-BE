package com.rtms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.JwtService;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.User;
import com.rtms.entity.VetShift;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.StallStatus;
import com.rtms.repository.*;
import com.rtms.service.CloudinaryService;
import com.rtms.service.EmailService;
import com.rtms.support.EmailCodes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OwnerAdmissionJourneyTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired HorseRepository horses;
    @Autowired StallRepository stalls;
    @Autowired VetShiftRepository shifts;
    @Autowired NotificationRepository notifications;
    @Autowired StableAreaRepository areas;
    @Autowired HorseAdmissionRepository admissions;
    @Autowired StallAssignmentRepository assignments;
    @Autowired JwtService jwt;
    @MockitoBean CloudinaryService cloudinary;
    @MockitoBean EmailService emailService;

    @Test
    void registeredOwnerSubmitsHorseAndManagerAdmitsItIntoChosenStall() throws Exception {
        mvc.perform(post("/api/auth/register").contentType("application/json").content("""
                {"fullName":"Chủ ngựa thử nghiệm","email":"journey-owner@rtms.local","phone":"0918888777",
                 "password":"JourneyOwner@123","confirmPassword":"JourneyOwner@123"}
                """))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/verify-email").contentType("application/json").content(
                        "{\"email\":\"journey-owner@rtms.local\",\"code\":\""
                                + EmailCodes.lastCode(emailService, "journey-owner@rtms.local") + "\"}"))
                .andExpect(status().isOk());
        var registration = mvc.perform(post("/api/auth/login").contentType("application/json").content("""
                {"email":"journey-owner@rtms.local","password":"JourneyOwner@123"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("HORSE_OWNER"))
                .andReturn().getResponse().getContentAsString();
        String ownerHeader = "Bearer " + json.readTree(registration).path("accessToken").asText();
        long ownerId = json.readTree(registration).path("user").path("id").asLong();
        var creation = mvc.perform(post("/api/horses").header("Authorization", ownerHeader)
                        .contentType("application/json").content("""
                                {"name":"Journey Horse","sex":"MALE","birthDate":"2021-03-15","external":false,"microchipId":"001234567890123"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(ownerId))
                .andExpect(jsonPath("$.registrationStatus").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        long horseId = json.readTree(creation).path("id").asLong();
        var draft = admissions.saveAndFlush(HorseAdmission.builder().horse(horses.getReferenceById(horseId))
                .status(AdmissionStatus.DRAFT).build());
        mvc.perform(get("/api/horses/" + horseId + "/review").header("Authorization", ownerHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(draft.getId()))
                .andExpect(jsonPath("$.status").value("DRAFT"));
        when(cloudinary.upload(any(), eq(true))).thenReturn(new CloudinaryService.Asset(
                "https://res.cloudinary.com/test/journey.png", "journey-photo", "image"));
        mvc.perform(multipart(org.springframework.http.HttpMethod.PUT, "/api/horses/" + horseId + "/photo")
                        .file(new MockMultipartFile("file", "horse.png", "image/png", new byte[]{1}))
                        .header("Authorization", ownerHeader))
                .andExpect(status().isOk());
        String submitPath = "/api/horses/" + horseId + "/submit";
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/owner/profile").header("Authorization", ownerHeader).contentType("application/json")
                        .content("{\"address\":\"Địa chỉ chủ ngựa\",\"taxCode\":\"1000000042\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)).andExpect(status().isBadRequest());
        when(cloudinary.upload(any(), eq(false))).thenReturn(new CloudinaryService.Asset(
                "https://res.cloudinary.com/test/journey-paper.pdf", "journey-paper", "raw"));
        mvc.perform(multipart("/api/horses/" + horseId + "/documents")
                        .file(new MockMultipartFile("file", "ownership.pdf", "application/pdf", new byte[]{1}))
                        .param("docType", "OWNERSHIP_PROOF").header("Authorization", ownerHeader))
                .andExpect(status().isCreated());
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)).andExpect(status().isBadRequest());
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content("{\"confirmed\":true,\"version\":\"1.0\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrationStatus").value("SUBMITTED"));

        long firstAdmissionId = draft.getId();
        assertThat(admissions.findFirstByHorse_IdOrderByIdDesc(horseId).orElseThrow().getId()).isEqualTo(firstAdmissionId);
        mvc.perform(post("/api/horses/" + horseId + "/cancel").header("Authorization", ownerHeader))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/admissions/" + firstAdmissionId + "/cancel").header("Authorization", ownerHeader))
                .andExpect(status().isConflict());
        assertThat(draft.getStatus()).isEqualTo(AdmissionStatus.SUBMITTED);

        var manager = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        manager.setMustChangePassword(false);
        users.saveAndFlush(manager);
        String managerHeader = "Bearer " + jwt.issue(manager).value();
        String terms = "/api/admissions/commitment";
        String accepted = "/api/admissions/" + firstAdmissionId + "/commitment";
        mvc.perform(get(terms).header("Authorization", managerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows.length()").value(8));
        String update = """
                {"version":"1.0","title":"Cam kết mới","rows":[
                  {"topic":"Lịch hẹn","owner":"Đến đúng giờ","club":"Thông báo lịch khám"}]}
                """;
        mvc.perform(put(terms).header("Authorization", ownerHeader).contentType("application/json").content(update))
                .andExpect(status().isForbidden());
        mvc.perform(put(terms).header("Authorization", managerHeader).contentType("application/json")
                        .content(update.replace("Đến đúng giờ", " ")))
                .andExpect(status().isBadRequest());
        mvc.perform(put(terms).header("Authorization", managerHeader).contentType("application/json").content(update))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1.1"));
        mvc.perform(put(terms).header("Authorization", managerHeader).contentType("application/json").content(update))
                .andExpect(status().isConflict());
        mvc.perform(get(terms).header("Authorization", ownerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Cam kết mới"))
                .andExpect(jsonPath("$.buttonLabel").value("Đã đọc và xác nhận"));
        mvc.perform(get(accepted).header("Authorization", ownerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1.0"))
                .andExpect(jsonPath("$.rows.length()").value(8));
        String managerLink = "/manager/admissions/" + firstAdmissionId;
        assertThat(notifications.findByUser_IdAndLinkStartingWithOrderByIdDesc(
                        manager.getId(), managerLink, org.springframework.data.domain.PageRequest.of(0, 20)))
                .filteredOn(n -> managerLink.equals(n.getLink()) && "Hồ sơ nhập chuồng mới".equals(n.getTitle()))
                .hasSize(1);
        mvc.perform(post("/api/admissions/" + firstAdmissionId + "/return").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"reason\":\"Bổ sung thông tin\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RETURNED"));
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)).andExpect(status().isBadRequest());
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content("{\"confirmed\":true,\"version\":\"1.0\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post(submitPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content("{\"confirmed\":true,\"version\":\"1.1\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrationStatus").value("SUBMITTED"));
        mvc.perform(get(accepted).header("Authorization", managerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value("1.1"))
                .andExpect(jsonPath("$.rows[0].owner").value("Đến đúng giờ"));
        assertThat(admissions.findFirstByHorse_IdOrderByIdDesc(horseId).orElseThrow().getId()).isEqualTo(firstAdmissionId);
        var area = areas.saveAndFlush(StableArea.builder().name("Journey test area").build());
        var stall = stalls.saveAndFlush(Stall.builder().area(area).code("JOURNEY-01").build());
        mvc.perform(get("/api/horses").param("registrationStatus", "SUBMITTED")
                        .header("Authorization", managerHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + horseId + ")].name").value("Journey Horse"));
        mvc.perform(post("/api/horses/" + horseId + "/approve").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"stallId\":" + stall.getId() + "}"))
                .andExpect(status().isConflict());
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var today = LocalDate.now();
        var nextDay = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        if (!shifts.existsByVet_IdAndShiftDateAndShiftType(vet.getId(), today, ShiftType.MORNING)) {
            shifts.save(new VetShift(vet, today, ShiftType.MORNING));
        }
        shifts.save(new VetShift(vet, nextDay, ShiftType.MORNING));
        mvc.perform(post("/api/horses/" + horseId + "/refer-to-vet").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"arrivalDate\":\"" + nextDay + "\",\"shiftType\":\"MORNING\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/horses/" + horseId + "/approve-dossier").header("Authorization", managerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dossierApproved").value(true));
        mvc.perform(post("/api/horses/" + horseId + "/refer-to-vet").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"arrivalDate\":\"" + nextDay + "\",\"shiftType\":\"MORNING\",\"stallId\":" + stall.getId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lifeStatus").value("PENDING_ADMISSION"));
        long admissionId = admissions.findFirstByHorse_IdOrderByIdDesc(horseId).orElseThrow().getId();
        mvc.perform(get("/api/horses/" + horseId + "/review").header("Authorization", managerHeader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papersChecked").value(false))
                .andExpect(jsonPath("$.reservedStall.id").value(stall.getId()));
        String vetHeader = "Bearer " + jwt.issue(vet).value();
        User otherVet = otherVet(vet);
        String otherHeader = "Bearer " + jwt.issue(otherVet).value();
        assertThat(notifications.existsByUser_IdAndLink(vet.getId(), "/vet/admission-exams/" + admissionId)).isFalse();
        assertThat(notifications.existsByUser_IdAndLink(otherVet.getId(), "/vet/admission-exams/" + admissionId)).isFalse();
        mvc.perform(post("/api/admissions/" + admissionId + "/exam").header("Authorization", otherHeader)
                        .contentType("application/json")
                        .content("{\"diagnosis\":\"Khỏe mạnh\",\"healthStatus\":\"ELIGIBLE\",\"fitForTraining\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admissions/" + admissionId + "/exam-decision").header("Authorization", otherHeader)
                        .contentType("application/json").content("{\"approvedForAdmission\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admissions/" + admissionId).header("Authorization", otherHeader))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admissions/" + admissionId + "/documents/1/file").header("Authorization", otherHeader))
                .andExpect(status().isNotFound());
        for (String subpath : java.util.List.of("/documents", "/medical-history")) {
            mvc.perform(get("/api/horses/" + horseId + subpath).header("Authorization", otherHeader))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/horses/" + horseId + subpath).header("Authorization", vetHeader))
                    .andExpect(status().isOk());
        }
        String assignmentPath = "/api/admissions/" + admissionId + "/assigned-vet";
        mvc.perform(put(assignmentPath).header("Authorization", managerHeader).contentType("application/json")
                        .content("{\"vetId\":" + otherVet.getId() + "}")).andExpect(status().isConflict());
        var removed = shifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(nextDay, ShiftType.MORNING).getFirst();
        mvc.perform(delete("/api/vet-shifts/" + removed.getId()).header("Authorization", managerHeader))
                .andExpect(status().isNoContent());
        assertThat(managerAlerts(manager.getId(), admissionId)).isEqualTo(1);
        shifts.save(new VetShift(otherVet, nextDay, ShiftType.MORNING));
        mvc.perform(put(assignmentPath).header("Authorization", managerHeader).contentType("application/json")
                        .content("{\"vetId\":" + otherVet.getId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignedVetId").value(otherVet.getId()));
        mvc.perform(get("/api/admissions/" + admissionId).header("Authorization", vetHeader))
                .andExpect(status().isNotFound());

        String exam = """
                {"diagnosis":"Khỏe mạnh","healthStatus":"ELIGIBLE","fitForTraining":true,"approvedForAdmission":true}
                """;
        mvc.perform(post("/api/admissions/" + admissionId + "/exam").header("Authorization", managerHeader)
                        .contentType("application/json").content(exam)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admissions/" + admissionId + "/exam").header("Authorization", otherHeader)
                        .contentType("application/json").content(exam)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admissions/" + admissionId + "/papers-check").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"papersMatch\":true}"))
                .andExpect(status().isBadRequest());
        for (int attempt = 1; attempt <= 5; attempt++) {
            mvc.perform(post("/api/auth/login").contentType("application/json").content(
                            json.writeValueAsString(java.util.Map.of("email", otherVet.getEmail(), "password", "WrongPassword@123"))))
                    .andExpect(status().is(attempt == 5 ? 423 : 401));
        }
        assertThat(managerAlerts(manager.getId(), admissionId)).isEqualTo(2);
        mvc.perform(post("/api/staff-accounts/" + otherVet.getId() + "/deactivate").header("Authorization", managerHeader))
                .andExpect(status().isOk());
        assertThat(managerAlerts(manager.getId(), admissionId)).isEqualTo(3);
        var workday = com.rtms.support.Workdays.onOrAfter(today);
        if (!shifts.existsByVet_IdAndShiftDateAndShiftType(vet.getId(), workday, ShiftType.MORNING)) {
            shifts.save(new VetShift(vet, workday, ShiftType.MORNING));
        }
        mvc.perform(post("/api/admissions/" + admissionId + "/reschedule").header("Authorization", managerHeader)
                        .contentType("application/json")
                        .content("{\"arrivalDate\":\"" + workday + "\",\"shiftType\":\"MORNING\"}"))
                .andExpect(status().isOk());
        admissions.findById(admissionId).orElseThrow().setArrivalDate(today); // ngựa đã đến, kể cả khi chạy vào Chủ nhật
        admissions.flush();
        mvc.perform(post("/api/admissions/" + admissionId + "/exam").header("Authorization", vetHeader)
                        .contentType("application/json").content(exam)).andExpect(status().isConflict());
        assertThat(notifications.existsByUser_IdAndLink(vet.getId(), "/vet/admission-exams/" + admissionId)).isFalse();
        mvc.perform(get("/api/admissions/exam-queue").header("Authorization", vetHeader))
                .andExpect(jsonPath("$.items[?(@.id == " + admissionId + ")]").isEmpty());
        mvc.perform(post("/api/admissions/" + admissionId + "/papers-check").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"papersMatch\":true}"))
                .andExpect(status().isOk());
        assertThat(notifications.existsByUser_IdAndLink(vet.getId(), "/vet/admission-exams/" + admissionId)).isTrue();
        mvc.perform(get("/api/admissions/exam-queue").header("Authorization", vetHeader))
                .andExpect(jsonPath("$.items[?(@.id == " + admissionId + ")]").isNotEmpty());
        mvc.perform(post("/api/admissions/" + admissionId + "/exam").header("Authorization", vetHeader)
                        .contentType("application/json").content(exam))
                .andExpect(status().isOk()).andExpect(jsonPath("$.horse.healthStatus").value("ELIGIBLE"));
        mvc.perform(get("/api/admissions/exam-queue").header("Authorization", vetHeader))
                .andExpect(jsonPath("$.items[?(@.id == " + admissionId + ")]").isEmpty());
        mvc.perform(post("/api/horses/" + horseId + "/approve").header("Authorization", vetHeader)
                        .contentType("application/json").content("{\"stallId\":" + stall.getId() + "}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(assignmentPath).header("Authorization", managerHeader).contentType("application/json")
                        .content("{\"vetId\":" + vet.getId() + "}")).andExpect(status().isConflict());
        var trainer = users.findByEmailIgnoreCase("trainer@rtms.local").orElseThrow();
        mvc.perform(post("/api/horses/" + horseId + "/approve").header("Authorization", managerHeader)
                        .contentType("application/json")
                        .content("{\"trainerId\":" + trainer.getId() + ",\"vetId\":" + vet.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationStatus").value("APPROVED"))
                .andExpect(jsonPath("$.lifeStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.stallId").value(stall.getId()));

        assertThat(horses.findById(horseId).orElseThrow().getStall().getId()).isEqualTo(stall.getId());
        assertThat(horses.findById(horseId).orElseThrow().getTrainer().getId()).isEqualTo(trainer.getId());
        assertThat(horses.findById(horseId).orElseThrow().getVet().getId()).isEqualTo(vet.getId());
        assertThat(stalls.findById(stall.getId()).orElseThrow().getStatus()).isEqualTo(StallStatus.OCCUPIED);
        assertThat(admissions.findAll()).anySatisfy(admission -> {
            assertThat(admission.getHorse().getId()).isEqualTo(horseId);
            assertThat(admission.getStatus()).isEqualTo(AdmissionStatus.ADMITTED);
            assertThat(admission.getDecidedBy().getId()).isEqualTo(manager.getId());
        });
        assertThat(assignments.findAll()).anySatisfy(assignment -> {
            assertThat(assignment.getHorse().getId()).isEqualTo(horseId);
            assertThat(assignment.getStall().getId()).isEqualTo(stall.getId());
            assertThat(assignment.getMovedOutAt()).isNull();
        });
        mvc.perform(get("/api/horses/" + horseId).header("Authorization", ownerHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lifeStatus").value("ACTIVE"));
    }
    @Test
    void ownerRequestsNewAppointmentAndManagerDeclinesOrApprovesWithoutLosingTheReservation() throws Exception {
        var ownerRole = roles.findByCode(RoleCode.HORSE_OWNER).orElseThrow();
        var owner = users.save(User.builder().role(ownerRole).email("reschedule-owner@journey.test")
                .fullName("Chủ ngựa hẹn lại").passwordHash("unused").active(true).emailVerified(true).build());
        var outsider = users.save(User.builder().role(ownerRole).email("reschedule-outsider@journey.test")
                .fullName("Chủ ngựa khác").passwordHash("unused").active(true).emailVerified(true).build());
        var manager = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        manager.setMustChangePassword(false);
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        String ownerHeader = "Bearer " + jwt.issue(owner).value();
        String managerHeader = "Bearer " + jwt.issue(manager).value();
        String vetHeader = "Bearer " + jwt.issue(vet).value();
        var horse = horses.save(Horse.builder().name("Ngựa xin dời lịch").sex(HorseSex.MALE).owner(owner)
                .lifeStatus(LifeStatus.PENDING_ADMISSION).registrationStatus(HorseRegistrationStatus.SUBMITTED).build());
        var admission = admissions.save(HorseAdmission.builder().horse(horse).status(AdmissionStatus.SUBMITTED).build());
        var area = areas.save(StableArea.builder().name("Khu xin dời lịch").build());
        var stall = stalls.save(Stall.builder().area(area).code("JOURNEY-REBOOK").build());
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        LocalDate tuesday = monday.plusDays(1);
        shifts.saveAll(List.of(new VetShift(vet, monday, ShiftType.MORNING),
                new VetShift(vet, tuesday, ShiftType.AFTERNOON)));
        String path = "/api/admissions/" + admission.getId();
        String requestPath = path + "/reschedule-request";
        String reason = "Xe vận chuyển không đến kịp";
        String payload = json.writeValueAsString(Map.of("reason", reason));

        mvc.perform(post(requestPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content(payload))
                .andExpect(status().isConflict());
        mvc.perform(post(path + "/approve-dossier").header("Authorization", managerHeader))
                .andExpect(status().isOk());
        mvc.perform(post(path + "/schedule").header("Authorization", managerHeader)
                        .contentType("application/json").content(json.writeValueAsString(Map.of(
                                "arrivalDate", monday, "shiftType", "MORNING", "stallId", stall.getId(), "vetId", vet.getId()))))
                .andExpect(status().isOk());
        long managerUnread = notifications.countByUser_IdAndReadFalse(manager.getId());
        mvc.perform(post(requestPath).header("Authorization", "Bearer " + jwt.issue(outsider).value())
                        .contentType("application/json").content(payload))
                .andExpect(status().isNotFound());
        mvc.perform(post(requestPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rescheduleRequest.reason").value(reason))
                .andExpect(jsonPath("$.rescheduleRequest.status").value("PENDING"))
                .andExpect(jsonPath("$.rescheduleRequest.requestedAt").isNotEmpty())
                .andExpect(jsonPath("$.arrivalDate").value(monday.toString()))
                .andExpect(jsonPath("$.shiftType").value("MORNING"))
                .andExpect(jsonPath("$.assignedVetId").value(vet.getId()))
                .andExpect(jsonPath("$.reservedStall.id").value(stall.getId()));
        mvc.perform(post(requestPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content(payload))
                .andExpect(status().isConflict());
        assertThat(notifications.countByUser_IdAndReadFalse(manager.getId())).isEqualTo(managerUnread + 1);
        assertThat(stalls.findById(stall.getId()).orElseThrow().getStatus()).isEqualTo(StallStatus.RESERVED);

        for (String header : List.of(ownerHeader, managerHeader)) {
            mvc.perform(get(path).header("Authorization", header)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.rescheduleRequest.reason").value(reason));
        }
        mvc.perform(get(path).header("Authorization", vetHeader)).andExpect(status().isOk())
                .andExpect(jsonPath("$.rescheduleRequest.reason").doesNotExist());

        long ownerUnread = notifications.countByUser_IdAndReadFalse(owner.getId());
        mvc.perform(post(requestPath + "/decline").header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"reason\":\"Giữ lịch hiện tại\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rescheduleRequest.status").value("DECLINED"))
                .andExpect(jsonPath("$.arrivalDate").value(monday.toString()));
        assertThat(notifications.countByUser_IdAndReadFalse(owner.getId())).isEqualTo(ownerUnread + 1);

        mvc.perform(post(requestPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rescheduleRequest.status").value("PENDING"));
        mvc.perform(post(path + "/reschedule").header("Authorization", managerHeader)
                        .contentType("application/json").content(json.writeValueAsString(Map.of(
                                "arrivalDate", tuesday, "shiftType", "AFTERNOON", "vetId", vet.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rescheduleRequest.status").value("APPROVED"))
                .andExpect(jsonPath("$.arrivalDate").value(tuesday.toString()))
                .andExpect(jsonPath("$.shiftType").value("AFTERNOON"))
                .andExpect(jsonPath("$.reservedStall.id").value(stall.getId()));
        admission.setPapersChecked(true);
        admissions.saveAndFlush(admission);
        mvc.perform(post(requestPath).header("Authorization", ownerHeader)
                        .contentType("application/json").content(payload))
                .andExpect(status().isConflict());
    }

    private long managerAlerts(Long managerId, long admissionId) {
        return notifications.findByUser_IdAndLinkStartingWithOrderByIdDesc(managerId,
                        "/manager/admissions/" + admissionId, org.springframework.data.domain.PageRequest.of(0, 30))
                .stream().filter(n -> n.getTitle().equals("Cần kiểm tra lịch khám nhập chuồng")).count();
    }

    @Test
    void managerCanEditShiftAndCannotCreateDuplicate() throws Exception {
        var manager = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        manager.setMustChangePassword(false);
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        String managerHeader = "Bearer " + jwt.issue(manager).value();
        LocalDate workday = LocalDate.of(2036, 1, 1).with(
                java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY));
        var request = new com.rtms.dto.request.VetShiftRequest(vet.getId(), workday, ShiftType.MORNING);
        String payload = json.writeValueAsString(request);
        var created = mvc.perform(post("/api/vet-shifts").header("Authorization", managerHeader)
                .contentType("application/json").content(payload)).andExpect(status().isCreated()).andReturn();
        String path = "/api/vet-shifts/" + json.readTree(created.getResponse().getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/vet-shifts").header("Authorization", managerHeader)
                .contentType("application/json").content(payload)).andExpect(status().isConflict());
        mvc.perform(put(path).header("Authorization", managerHeader).contentType("application/json")
                        .content(json.writeValueAsString(new com.rtms.dto.request.VetShiftRequest(
                                vet.getId(), workday, ShiftType.AFTERNOON))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.shiftType").value("AFTERNOON"));
        mvc.perform(delete(path).header("Authorization", managerHeader)).andExpect(status().isNoContent());
        assertThat(shifts.calendar(workday, workday, vet.getId())).isEmpty();
    }

    /** Bác sĩ thứ hai: vet2 của dữ liệu demo nếu có (lịch trực chia đều cho mọi bác sĩ), không thì tạo mới. */
    private User otherVet(User vet) {
        var demo = users.findByEmailIgnoreCase("vet2@rtms.local");
        if (demo.isPresent()) return demo.get();
        return users.saveAndFlush(User.builder().role(vet.getRole()).email("second-vet@journey.test")
                .fullName("Bác sĩ thứ hai").passwordHash("unused").active(true).emailVerified(true).build());
    }

    @Test
    void managerGeneratesBalancedWeekExceptHolidaysAndVetSeesOnlyOwnShifts() throws Exception {
        var manager = users.findByEmailIgnoreCase("admin@rtms.local").orElseThrow();
        manager.setMustChangePassword(false);
        var vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        var second = otherVet(vet);
        // Chỉ để hai bác sĩ nhận ca: dữ liệu demo còn vet1, vet3, vet4.
        users.findAll().stream().filter(u -> u.getRole().getCode() == com.rtms.entity.enums.RoleCode.VETERINARIAN
                && !u.getId().equals(vet.getId()) && !u.getId().equals(second.getId())).forEach(u -> u.setActive(false));
        users.flush();
        String managerHeader = "Bearer " + jwt.issue(manager).value();
        String vetHeader = "Bearer " + jwt.issue(vet).value();
        LocalDate monday = LocalDate.of(2035, 1, 1).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY));
        mvc.perform(put("/api/club-holidays/" + monday.plusDays(1)).header("Authorization", managerHeader)
                        .contentType("application/json").content("{\"name\":\"Nghỉ lễ\"}"))
                .andExpect(status().isOk());
        for (LocalDate closed : java.util.List.of(monday.plusDays(1))) {
            mvc.perform(post("/api/vet-shifts").header("Authorization", managerHeader)
                            .contentType("application/json").content(json.writeValueAsString(
                                    new com.rtms.dto.request.VetShiftRequest(vet.getId(), closed, ShiftType.MORNING))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/vet-shifts/generate-week").param("weekOf", monday.toString())
                        .header("Authorization", vetHeader)).andExpect(status().isForbidden());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/vet-shifts/generate-week").param("weekOf", monday.toString())
                            .header("Authorization", managerHeader))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(12))
                    .andExpect(jsonPath("$[?(@.emergencyOnly == true)]", org.hamcrest.Matchers.hasSize(2)));
        }
        var firstShifts = shifts.calendar(monday, monday.plusDays(6), vet.getId());
        var secondShifts = shifts.calendar(monday, monday.plusDays(6), second.getId());
        var sunday = monday.plusDays(6);
        var duty = shifts.calendar(sunday, sunday, null);
        assertThat(duty).hasSize(2);
        var assigned = duty.get(0).getVet().getId();
        assertThat(duty).allMatch(s -> assigned.equals(s.getVet().getId()));
        var other = assigned.equals(vet.getId()) ? second : vet;
        mvc.perform(post("/api/vet-shifts").header("Authorization", managerHeader)
                        .contentType("application/json").content(json.writeValueAsString(
                                new com.rtms.dto.request.VetShiftRequest(other.getId(), sunday, ShiftType.MORNING))))
                .andExpect(status().isConflict());
        assertThat(firstShifts).hasSize(assigned.equals(vet.getId()) ? 7 : 5);
        assertThat(secondShifts).hasSize(12 - firstShifts.size());
        mvc.perform(get("/api/vet-shifts").param("weekOf", monday.toString()).header("Authorization", vetHeader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(firstShifts.size()))
                .andExpect(jsonPath("$[?(@.vetId == " + second.getId() + ")]").isEmpty());
    }

}
