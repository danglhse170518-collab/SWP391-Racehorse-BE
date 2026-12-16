package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.config.security.JwtService;
import com.rtms.entity.Horse;
import com.rtms.entity.HorseAdmission;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.OwnerProfile;
import com.rtms.entity.StableArea;
import com.rtms.entity.Stall;
import com.rtms.entity.User;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.StallStatus;
import com.rtms.repository.HorseAdmissionRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.MedicalRecordRepository;
import com.rtms.repository.NotificationRepository;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StableAreaRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.UserRepository;
import com.rtms.service.CloudinaryService;
import com.rtms.service.EmailService;
import com.rtms.support.ContractTestSupport;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdmissionContractFlowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired OwnerProfileRepository profiles;
    @Autowired HorseRepository horses;
    @Autowired StableAreaRepository areas;
    @Autowired StallRepository stalls;
    @Autowired HorseAdmissionRepository admissions;
    @Autowired MedicalRecordRepository exams;
    @Autowired NotificationRepository notifications;
    @MockitoBean CloudinaryService cloudinary;
    @MockitoBean EmailService emailService;

    @Test
    void onlyDesignatedPartiesCanSignExactVersionAndAdmitRequiresBothSignatures() throws Exception {
        var parties = setup();
        String admissionPath = "/api/admissions/" + parties.admission().getId();
        String approve = "/api/horses/" + parties.admission().getHorse().getId() + "/approve";
        request(post(admissionPath + "/admit"), parties.manager(), Map.of())
                .andExpect(status().isConflict());
        request(post(approve), parties.manager(), Map.of()).andExpect(status().isConflict());
        assertThat(parties.admission().getReservedStall().getStatus()).isEqualTo(StallStatus.RESERVED);

        var contract = createContract(parties);
        long id = contract.path("id").asLong();
        var firstVersion = contract.path("version");
        String path = "/api/contracts/" + id;
        request(get(path), parties.otherOwner(), null).andExpect(status().isNotFound());
        request(post(path + "/send"), parties.manager(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_OWNER"));
        assertThat(notifications.existsByUser_IdAndLink(parties.owner().getId(), "/owner/contracts/" + id)).isTrue();

        var signature = ContractTestSupport.signPayload(firstVersion);
        var unconfirmed = ContractTestSupport.signPayload(firstVersion);
        unconfirmed.put("acceptsCompensation", false);
        request(post(path + "/sign"), parties.owner(), unconfirmed).andExpect(status().isBadRequest());
        request(post(path + "/sign"), parties.otherOwner(), signature).andExpect(status().isNotFound());
        request(post(path + "/sign"), parties.owner(), signature)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_MANAGER"))
                .andExpect(jsonPath("$.signatures[0].confirmedAt").isNotEmpty())
                .andExpect(jsonPath("$.signatures[0].acceptedTerms").isNotEmpty());
        request(post(path + "/sign"), parties.owner(), signature).andExpect(status().isConflict());
        request(post(path + "/sign"), parties.otherManager(), signature).andExpect(status().isForbidden());
        request(post(admissionPath + "/admit"), parties.manager(), Map.of()).andExpect(status().isConflict());

        var wrongHash = ContractTestSupport.signPayload(firstVersion);
        wrongHash.put("contentHash", "0".repeat(64));
        request(post(path + "/sign"), parties.manager(), wrongHash).andExpect(status().isConflict());
        request(post(path + "/sign"), parties.manager(), signature)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SIGNED"))
                .andExpect(jsonPath("$.signatures.length()").value(2));
        request(get(path + "/pdf"), parties.otherOwner(), null).andExpect(status().isNotFound());
        byte[] pdf = request(get(path + "/pdf"), parties.owner(), null).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        try (var document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains("Câu lạc bộ Ánh Dương", "Nguyễn Văn An",
                    parties.owner().getFullName(), parties.manager().getFullName());
            int imageCount = 0;
            for (var page : document.getPages()) {
                for (var name : page.getResources().getXObjectNames()) {
                    if (page.getResources().isImageXObject(name)) imageCount++;
                }
            }
            assertThat(imageCount).isGreaterThanOrEqualTo(2);
        }
        request(post(admissionPath + "/admit"), parties.manager(), Map.of())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ADMITTED"));
    }

    @Test
    void revisedCompensationCreatesNewVersionAndCannotReuseOldSignature() throws Exception {
        var parties = setup();
        JsonNode original = createContract(parties);
        String path = "/api/contracts/" + original.path("id").asLong();
        var firstVersion = original.path("version");

        request(post(path + "/send"), parties.manager(), null).andExpect(status().isOk());
        request(post(path + "/sign"), parties.owner(), ContractTestSupport.signPayload(firstVersion))
                .andExpect(status().isOk());
        request(post(path + "/sign"), parties.manager(), ContractTestSupport.signPayload(firstVersion))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SIGNED"));
        request(post(path + "/request-revision"), parties.owner(), Map.of("reason", "Đề nghị điều chỉnh bồi thường và cấp cứu",
                        "emergency", Map.of("consent", true, "costLimit", 6_000_000,
                                "contactName", "Nguyễn Văn An", "contactPhone", "0901234567")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVISION_REQUESTED"))
                .andExpect(jsonPath("$.emergencyProposal.costLimit").value(6_000_000));

        var terms = ContractTestSupport.terms();
        terms.put("compensationTerms", "Lập biên bản sự cố trước khi xác định mức bồi thường.");
        terms.put("emergencyCostLimit", 6_000_000);
        var revised = body(request(put(path), parties.manager(), Map.of("terms", terms))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version.number").value(2))
                .andExpect(jsonPath("$.signatures").isEmpty())).path("version");
        assertThat(revised.path("id").asLong()).isNotEqualTo(firstVersion.path("id").asLong());
        assertThat(revised.path("contentHash").asText()).isNotEqualTo(firstVersion.path("contentHash").asText());
        request(get(path + "/pdf"), parties.owner(), null).andExpect(status().isConflict());
        request(get(path + "/pdf").param("version", "1"), parties.owner(), null)
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF));
        request(post("/api/admissions/" + parties.admission().getId() + "/admit"), parties.manager(), Map.of())
                .andExpect(status().isConflict());
        request(post(path + "/send"), parties.manager(), null).andExpect(status().isOk());
        request(post(path + "/sign"), parties.owner(), ContractTestSupport.signPayload(firstVersion))
                .andExpect(status().isConflict());
        request(post(path + "/sign"), parties.owner(), ContractTestSupport.signPayload(revised))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_MANAGER"));
        request(post(path + "/sign"), parties.manager(), ContractTestSupport.signPayload(revised))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SIGNED"));
    }

    private JsonNode createContract(Parties parties) throws Exception {
        return body(request(post("/api/admissions/{id}/contracts", parties.admission().getId()),
                parties.manager(), Map.of("terms", ContractTestSupport.terms(),
                        "representativeId", parties.manager().getId()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT")));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private ResultActions request(MockHttpServletRequestBuilder request, User user, Object payload) throws Exception {
        request.header("Authorization", "Bearer " + jwt.issue(user).value());
        if (payload != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload));
        return mvc.perform(request);
    }

    private Parties setup() {
        User owner = account("contract-owner", "Chủ ngựa Đặng Minh", RoleCode.HORSE_OWNER);
        User otherOwner = account("contract-other-owner", "Chủ ngựa khác", RoleCode.HORSE_OWNER);
        User manager = account("contract-manager", "Quản lý Trần Bảo", RoleCode.CLUB_MANAGER);
        User otherManager = account("contract-other-manager", "Quản lý khác", RoleCode.CLUB_MANAGER);
        User vet = users.findByEmailIgnoreCase("vet@rtms.local").orElseThrow();
        profiles.save(OwnerProfile.builder().user(owner).address("1 Lê Lợi, TP. Hồ Chí Minh")
                .taxCode("2000000020").build());
        var horse = horses.save(Horse.builder().code("HR-CONTRACT").name("Sao Đêm").owner(owner)
                .microchipId("099001122003344").sex(HorseSex.FEMALE).lifeStatus(LifeStatus.PENDING_ADMISSION)
                .registrationStatus(HorseRegistrationStatus.SUBMITTED).healthStatus(HealthStatus.ELIGIBLE).build());
        var area = areas.save(StableArea.builder().name("Khu hợp đồng").build());
        var stall = stalls.save(Stall.builder().area(area).code("CT-01").status(StallStatus.RESERVED).build());
        var exam = exams.save(MedicalRecord.builder().horse(horse).vet(vet).diagnosis("Khỏe mạnh")
                .examDate(LocalDateTime.now()).approvedForAdmission(true).build());
        var admission = admissions.save(HorseAdmission.builder().horse(horse)
                .status(AdmissionStatus.SCHEDULED).papersChecked(true).reservedStall(stall)
                .arrivalDate(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1))
                .assignedVet(vet).examRecord(exam).build());
        return new Parties(owner, otherOwner, manager, otherManager, admission);
    }

    private User account(String email, String name, RoleCode role) {
        return users.save(User.builder().fullName(name).email(email + "@test.local")
                .role(roles.findByCode(role).orElseThrow()).passwordHash("unused")
                .active(true).emailVerified(true).mustChangePassword(false).build());
    }

    private record Parties(User owner, User otherOwner, User manager, User otherManager, HorseAdmission admission) {}
}
