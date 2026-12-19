package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.enums.HealthStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Gỡ khóa tập bằng một phiếu: phiếu gỡ khóa xác nhận luôn hồi phục. */
class TrainingLockClearanceTest extends TrainingTestBase {
    @Autowired HorseTreatmentService treatment;
    @Autowired EmergencyTrainingLockService emergency;
    @Autowired RoutineExamService routineExams;
    @Autowired ObjectMapper json;
    @Autowired Clock fixedClock;

    /** Bệnh án ghi giờ thật, nên phiếu kiểm tra cũng phải chạy theo giờ thật để so sánh được trước sau. */
    @BeforeEach
    void useRealTime() {
        setClock(Clock.systemDefaultZone());
    }

    @AfterEach
    void restoreClock() {
        setClock(fixedClock);
    }

    private void setClock(Clock value) {
        ReflectionTestUtils.setField(AopTestUtils.<Object>getTargetObject(injuryChecks), "clock", value);
    }

    private TreatmentExamRequest exam(String body) throws Exception {
        return json.readValue(body, TreatmentExamRequest.class);
    }

    @Test
    void oneClearanceFormConfirmsRecoveryAndLiftsTheLock() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        // Còn hẹn tái khám ở ngày sau vẫn gỡ được bằng phiếu gỡ khóa.
        treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Đau chân","recovered":false,"severity":"MODERATE","injuryLocation":"Chân trước","followUpDate":"%s"}
                """.formatted(LocalDate.now().plusDays(5))));
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.INJURED);

        injuryChecks.submit(id, vet.getId(), clearChecklist());
        assertThat(horse.isTrainingLocked()).isTrue();
        assertThat(emergency.lift(id, vet.getId(), "Đã khỏi").trainingLocked()).isFalse();

        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.ELIGIBLE);
        assertThat(HorseTreatmentService.needsFollowUp(horse)).isFalse();
        var record = medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(id).orElseThrow();
        assertThat(record.getExamType()).isEqualTo(com.rtms.entity.enums.ExamType.FOLLOW_UP);
        assertThat(record.getRecovered()).isTrue();
        assertThat(emergency.history(id, auth(vet)).getFirst().recoveryRecordId()).isEqualTo(record.getId());
    }

    @Test
    void problemFoundAfterTheClearanceFormKeepsTheLock() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        // Phiếu lập trước lần khám: đồng hồ máy có thể trả cùng một thời điểm cho hai bước liền nhau.
        setClock(Clock.offset(Clock.systemDefaultZone(), java.time.Duration.ofSeconds(-1)));
        injuryChecks.submit(id, vet.getId(), clearChecklist());
        useRealTime();
        treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Vẫn đau","recovered":false}
                """));
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Phiếu cũ")).hasMessageContaining("mới hơn");
        assertThat(horse.isTrainingLocked()).isTrue();

        injuryChecks.submit(id, vet.getId(), clearChecklist());
        assertThat(emergency.lift(id, vet.getId(), "Phiếu mới").trainingLocked()).isFalse();
    }

    @Test
    void routineExamAfterRecoveryDoesNotBlockLiftingAndTemplateStaysVisible() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        injuryChecks.plan(id, vet.getId(), new InjuryCheckService.PlanRequest("Theo dõi",
                com.rtms.entity.enums.ShiftType.of(java.time.LocalTime.now()), LocalDate.now(), java.util.List.of("Nhịp thở")));
        var recovery = treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Đã hồi phục","recovered":true}
                """));
        routineExams.record(id, auth(vet), new com.rtms.dto.request.RoutineExamRequest(
                HealthStatus.ELIGIBLE, BigDecimal.valueOf(450), null, null, null, null));
        assertThat(injuryChecks.week(id, LocalDate.now()).currentTemplate().labels()).containsExactly("Nhịp thở");

        var base = clearChecklist();
        injuryChecks.submit(id, vet.getId(), new InjuryCheckService.Form(base.appetite(), base.behavior(), base.injurySite(),
                base.discomfort(), base.mobility(), base.decision(), base.note(),
                java.util.List.of(new InjuryCheckService.Item("Nhịp thở", base.appetite(), null))));
        assertThat(emergency.lift(id, vet.getId(), "Đã khỏi").trainingLocked()).isFalse();
        assertThat(emergency.history(id, auth(vet)).getFirst().recoveryRecordId()).isEqualTo(recovery.id());
    }
}
