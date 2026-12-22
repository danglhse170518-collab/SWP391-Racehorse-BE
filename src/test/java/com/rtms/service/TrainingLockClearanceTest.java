package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.entity.enums.HealthStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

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

    private TreatmentExamRequest exam(String body) throws Exception {
        return json.readValue(body, TreatmentExamRequest.class);
    }

    @Test
    void onDutyDoctorCannotWriteChecksOrLiftAnotherDoctorsLock() {
        var other = user("cover@flow.test", com.rtms.entity.enums.RoleCode.VETERINARIAN);
        assignMorningDuty(other);
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        assertThatThrownBy(() -> injuryChecks.submit(id, other.getId(), clearChecklist()))
                .hasMessageContaining("phụ trách");
        injuryChecks.submit(id, vet.getId(), clearChecklist());
        assertThatThrownBy(() -> emergency.lift(id, other.getId(), "Đã khỏi")).hasMessageContaining("phụ trách");
        assertThat(horse.isTrainingLocked()).isTrue();
    }

    @Test
    void liftCannotCreateASecondFollowUpToday() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Chưa khỏi","recovered":false,"followUpDate":"%s"}
                """.formatted(TODAY)));
        injuryChecks.clearance(id, vet.getId(), clearChecklist(), null);
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Đã khỏi")).hasMessageContaining("hôm nay");
        assertThat(horse.isTrainingLocked()).isTrue();
    }

    @Test
    void oneClearanceFormConfirmsRecoveryAndLiftsTheLock() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        // Không được dùng phiếu gỡ khóa riêng để bỏ qua lịch hẹn.
        var appointment = treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Đau chân","recovered":false,"severity":"MODERATE","injuryLocation":"Chân trước","followUpDate":"%s"}
                """.formatted(FRIDAY)));
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.INJURED);
        var original = medicalRecords.findById(appointment.id()).orElseThrow();
        assertThat(original.getFollowUpDate()).isNotNull();
        var lock = locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst();
        lock.setPlacedAt(TODAY.minusDays(1).atTime(9, 0));
        lock.getRecord().setExamDate(lock.getPlacedAt());
        original.setExamDate(TODAY.minusDays(1).atTime(10, 0));

        assertThatThrownBy(() -> injuryChecks.clearance(id, vet.getId(), clearChecklist(), null))
                .isInstanceOf(com.rtms.exception.ApiException.class);
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Quá sớm")).hasMessageContaining("Chưa đến");
        original.setFollowUpDate(TODAY);
        injuryChecks.clearance(id, vet.getId(), clearChecklist(), null);
        assertThat(horse.isTrainingLocked()).isTrue();
        assertThat(emergency.lift(id, vet.getId(), "Đã khỏi").trainingLocked()).isFalse();

        assertThat(original.getFollowUpDate()).isNull();
        assertThat(original.getDiagnosis()).isEqualTo("Đau chân");
        assertThat(horse.getHealthStatus()).isEqualTo(HealthStatus.ELIGIBLE);
        assertThat(HorseTreatmentService.needsFollowUp(horse)).isFalse();
        var record = medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(id).orElseThrow();
        assertThat(record.getExamType()).isEqualTo(com.rtms.entity.enums.ExamType.FOLLOW_UP);
        assertThat(record.getRecovered()).isTrue();
        assertThat(emergency.history(id, auth(vet)).getFirst().recoveryRecordId()).isEqualTo(record.getId());
    }

    @Test
    void confirmedRecoveryClearsAppointmentBeforeManualUnlock() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Chấn thương");
        var appointment = treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Theo dõi","recovered":false,"followUpDate":"%s"}
                """.formatted(LocalDate.now(fixedClock))));
        var original = medicalRecords.findById(appointment.id()).orElseThrow();
        assertThat(original.getFollowUpDate()).isNotNull();
        var lock = locks.findByHorse_IdAndLiftedAtIsNull(id).getFirst();
        lock.setPlacedAt(TODAY.minusDays(1).atTime(9, 0));
        lock.getRecord().setExamDate(lock.getPlacedAt());
        original.setExamDate(TODAY.minusDays(1).atTime(10, 0));
        treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Đã khỏe","recovered":true}
                """));
        assertThat(original.getFollowUpDate()).isNull();
        assertThat(horse.isTrainingLocked()).isTrue();
    }

    @Test
    void problemFoundAfterTheClearanceFormKeepsTheLock() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        injuryChecks.submit(id, vet.getId(), clearChecklist());
        treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Vẫn đau","recovered":false,"followUpDate":"%s"}
                """.formatted(TODAY)));
        medicalRecords.findFirstByHorse_IdOrderByExamDateDescIdDesc(id).orElseThrow().setExamDate(TODAY.atTime(10, 1));
        assertThatThrownBy(() -> emergency.lift(id, vet.getId(), "Phiếu cũ")).hasMessageContaining("mới hơn");
        assertThat(horse.isTrainingLocked()).isTrue();

        assertThatThrownBy(() -> injuryChecks.submit(id, vet.getId(), clearChecklist()))
                .isInstanceOf(com.rtms.exception.ApiException.class);
    }

    @Test
    void routineExamAfterRecoveryDoesNotBlockLiftingAndTemplateStaysVisible() throws Exception {
        var id = horse.getId();
        emergency.place(id, vet.getId(), "Nghi chấn thương");
        injuryChecks.plan(id, vet.getId(), new InjuryCheckService.PlanRequest("Theo dõi",
                com.rtms.entity.enums.ShiftType.MORNING, TODAY, java.util.List.of("Nhịp thở")));
        var recovery = treatment.record(id, auth(vet), exam("""
                {"diagnosis":"Đã hồi phục","recovered":true}
                """));
        routineExams.record(id, auth(vet), new com.rtms.dto.request.RoutineExamRequest(
                HealthStatus.ELIGIBLE, BigDecimal.valueOf(450), null, null, null, null));
        assertThat(injuryChecks.week(id, TODAY).currentTemplate().labels()).containsExactly("Nhịp thở");

        var base = clearChecklist();
        injuryChecks.clearance(id, vet.getId(), new InjuryCheckService.Form(base.appetite(), base.behavior(), base.injurySite(),
                base.discomfort(), base.mobility(), base.decision(), base.note(),
                java.util.List.of(new InjuryCheckService.Item("Nhịp thở", base.appetite(), null))), null);
        assertThat(emergency.lift(id, vet.getId(), "Đã khỏi").trainingLocked()).isFalse();
        assertThat(emergency.history(id, auth(vet)).getFirst().recoveryRecordId()).isEqualTo(recovery.id());
    }
}
