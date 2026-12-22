package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.dto.request.DirectPurchaseRequest;
import com.rtms.dto.request.SaveSupplyRequest;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.Incident;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.IncidentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.transaction.TestTransaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Riêng DB cho test này để kiểm tra rollback và đọc lại dữ liệu qua nhiều giao dịch độc lập.
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:flow03;MODE=MySQL;DB_CLOSE_DELAY=-1")
@DirtiesContext
class VeterinaryCareFlowTest extends TrainingTestBase {
    @Autowired HorseTreatmentService treatment;
    @Autowired IncidentService incidents;
    @Autowired IncidentRepository incidentRepository;
    @Autowired EmergencyTrainingLockService emergency;
    @Autowired SupplyService supplies;
    @Autowired StallService stallService;
    @Autowired CostEntryService costs;
    @Autowired ObjectMapper json;

    private int medicine(String code) {
        return supplies.create(new SaveSupplyRequest(code, code, SupplyCategory.MEDICINE, "viên",
                BigDecimal.valueOf(1000), null, true)).id();
    }

    @Test
    void rejectsEntireShortOrderThenDispensesOnceAndRequiresRecoveryForEachLock() throws Exception {
        var vetUser = auth(vet);
        var ownerUser = auth(owner);
        var managerUser = auth(manager);
        var id = horse.getId();
        var incidentId = incidentRepository.save(Incident.builder().horse(horse).reportedBy(groom)
                .incidentType(IncidentType.LAMENESS).reportedAt(LocalDateTime.now()).build()).getId();
        assignMorningDuty(vet);
        incidents.acknowledge(vetUser, incidentId);
        int store = stallService.getMedicineStore().getId();
        int first = medicine("RX-A");
        int second = medicine("RX-B");
        supplies.purchase(new DirectPurchaseRequest(first, store, BigDecimal.TEN, BigDecimal.ONE), managerUser);
        var request = json.readValue("""
                {"symptoms":"Đi khập khiễng","diagnosis":"Kiểm tra chân","severity":"SEVERE",
                "injuryLocation":"Chân trước","followUpDate":"%s","examFee":50000,"medicines":[
                {"supplyId":%d,"quantity":2,"dosage":"A","durationDays":2},
                {"supplyId":%d,"quantity":1,"dosage":"B","durationDays":1}]}
                """.formatted(TODAY, first, second), TreatmentExamRequest.class);
        TestTransaction.flagForCommit();
        TestTransaction.end();

        assertThatThrownBy(() -> treatment.examineIncident(incidentId, vetUser, request))
                .isInstanceOf(ApiException.class).hasMessageContaining("Không đủ");
        assertThat(supplies.bookQuantity(first, store)).isEqualByComparingTo("10");
        assertThat(incidents.get(vetUser, incidentId).status()).isEqualTo("IN_PROGRESS");
        assertThat(medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(id)).isEmpty();
        assertThat(costs.monthly(id, YearMonth.now(), managerUser).entries()).isEmpty();
        assertThat(titlesOf(owner)).doesNotContain("Cập nhật sức khỏe ngựa");

        supplies.purchase(new DirectPurchaseRequest(second, store, BigDecimal.ONE, BigDecimal.ONE), managerUser);
        var result = treatment.examineIncident(incidentId, vetUser, request);
        assertThat(result.exam().incidentId()).isEqualTo(incidentId);
        assertThat(titlesOf(owner)).containsOnlyOnce("Cập nhật sức khỏe ngựa");
        assertThat(titlesOf(groom)).doesNotContain("Cập nhật sức khỏe ngựa");
        assertThat(result.exam().healthStatus()).isEqualTo(HealthStatus.INJURED);
        assertThat(result.lock().medicalRecordId()).isEqualTo(result.exam().id());
        assertThat(result.exam().medicines()).hasSize(2);
        assertThat(incidents.get(vetUser, incidentId).status()).isEqualTo("CLOSED");
        assertThatThrownBy(() -> treatment.examineIncident(incidentId, vetUser, request)).isInstanceOf(ApiException.class);
        assertThat(supplies.bookQuantity(first, store)).isEqualByComparingTo("8");
        assertThat(supplies.bookQuantity(second, store)).isEqualByComparingTo("0");
        assertThat(costs.monthly(id, YearMonth.now(), managerUser).total()).isEqualByComparingTo("53000");
        assertThat(costs.monthly(id, YearMonth.now(), ownerUser).total()).isEqualByComparingTo("0");

        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Chưa có phiếu")).hasMessageContaining("checklist");
        var recovery = treatment.record(id, vetUser, json.readValue("""
                {"diagnosis":"Đã hồi phục","recovered":true}
                """, TreatmentExamRequest.class));
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Thiếu phiếu")).hasMessageContaining("checklist");
        assertThat(injuryChecks.week(id, TODAY).clearance()).isNotNull();
        assertThatThrownBy(() -> injuryChecks.submit(id, vet.getId(), clearChecklist())).isInstanceOf(ApiException.class);
        injuryChecks.clearance(id, vet.getId(), clearChecklist(), null);
        assertThat(emergency.lift(id, vet.getId(), "Đã khám").trainingLocked()).isFalse();
        assertThat(emergency.history(id, ownerUser).getFirst().recoveryRecordId()).isEqualTo(recovery.id());
        assertThat(titlesOf(owner)).anyMatch(t -> t.contains("gỡ khóa"));
        assertThat(titlesOf(trainer)).anyMatch(t -> t.contains("gỡ khóa"));
        emergency.place(id, vet.getId(), "Sự cố mới");
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Dùng kết quả cũ")).hasMessageContaining("checklist");
    }
}
