package com.rtms.service;

import com.rtms.dto.response.HorseFitnessResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.MedicalRecord;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chủ ngựa chỉ thấy kết quả buổi DONE đã được HLV đánh giá (evaluatedAt khác null) trên /fitness:
 * danh sách buổi, cân nặng và số cảnh báo. Các vai trò khác giữ nguyên dữ liệu đầy đủ.
 */
class OwnerFitnessVisibilityTest extends TrainingTestBase {

    @Autowired TrainingDashboardService dashboardService;
    @Autowired HorseWeightService weightService;

    private final LocalDate today = TODAY;
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(60), today.plusDays(30));
    }

    private TrainingSession done(int daysAgo) {
        return session(plan, today.minusDays(daysAgo), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
    }

    private TrainingSession evaluate(TrainingSession s) {
        s.setRating(4);
        s.setTrainerComment("Ổn");
        s.setEvaluatedAt(LocalDateTime.now());
        return sessions.save(s);
    }

    private VitalSign vital(TrainingSession s, int hr, String temp, String weight) {
        return vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(hr)
                .temperatureC(new BigDecimal(temp)).weightKg(weight == null ? null : new BigDecimal(weight)).build());
    }

    private ThresholdAlert alert(VitalSign v) {
        return alerts.save(ThresholdAlert.builder().vitalSign(v).horse(horse).metric(AlertMetric.HEART_RATE)
                .value(new BigDecimal("230.0")).threshold(new BigDecimal("220.0")).build());
    }

    private HorseFitnessResponse asOwner() {
        return dashboardService.fitness(horse.getId(), auth(owner));
    }

    private HorseFitnessResponse asTrainer() {
        return dashboardService.fitness(horse.getId(), auth(trainer));
    }

    /** Hai buổi A (cũ hơn) và B: A 88 bpm 491,7 kg không cảnh báo; B 224 bpm 502,4 kg hai cảnh báo mở. Ngựa nhập trại 480 kg. */
    private TrainingSession a, b;

    private void scenarioAB() {
        horse.setWeightKg(new BigDecimal("480.0"));
        horse.setAdmittedAt(today.minusMonths(6));
        horses.save(horse);
        a = done(2);
        vital(a, 88, "38.2", "491.7");
        b = done(1);
        VitalSign vb = vital(b, 224, "40.3", "502.4");
        alert(vb);
        alert(vb);
    }

    // ---- bảng 3 mốc ---------------------------------------------------------------------------------

    @Test
    void bothPendingShowsNothingButTheAdmissionWeight() {
        scenarioAB();

        HorseFitnessResponse r = asOwner();

        assertThat(r.recentSessions()).isEmpty();
        assertThat(r.openAlertCount()).isZero();
        assertThat(r.currentWeightKg()).isEqualByComparingTo("480.0");
        assertThat(r.currentWeightSource()).isEqualTo("ADMISSION");
        assertThat(r.weightHistory()).extracting(w -> w.weightKg().toPlainString()).containsExactly("480.0");
        assertThat(r.weightChangeKg()).isNull();
        assertThat(r.weightChangePct()).isNull();
    }

    @Test
    void onlyAEvaluatedShowsAAndNeverRevealsB() {
        scenarioAB();
        evaluate(a);

        HorseFitnessResponse r = asOwner();

        assertThat(r.recentSessions()).extracting(s -> s.sessionId()).containsExactly(a.getId());
        assertThat(r.recentSessions().get(0).heartRateBpm()).isEqualTo(88);
        assertThat(r.openAlertCount()).isZero();
        assertThat(r.currentWeightKg()).isEqualByComparingTo("491.7");
        assertThat(r.currentWeightSource()).isEqualTo("VITAL_SIGN");
        assertThat(r.weightHistory()).extracting(w -> w.weightKg().toPlainString()).containsExactly("491.7");
        assertThat(r.weightChangeKg()).isNull();
        assertThat(r.weightChangePct()).isNull();
    }

    @Test
    void admissionWeightIsAlwaysReturnedSeparatelyFromTheHistory() {
        scenarioAB(); // ngựa nhập trại 480 kg cách đây 6 tháng
        evaluate(a);
        evaluate(b);

        for (HorseFitnessResponse r : new HorseFitnessResponse[]{asOwner(), asTrainer()}) {
            assertThat(r.admissionWeightKg()).isEqualByComparingTo("480.0");
            assertThat(r.admissionWeightDate()).isEqualTo(today.minusMonths(6));
            // đã có cân sau tập: weightHistory vẫn chỉ gồm các lần cân đó, không lẫn mốc nhập trại
            assertThat(r.weightHistory()).extracting(w -> w.source()).doesNotContain("ADMISSION");
            assertThat(r.currentWeightKg()).isEqualByComparingTo("502.4");
        }
    }

    @Test
    void admissionWeightIsNullWithoutOneAndHasNullDateWhenAdmissionDateIsUnknown() {
        horse.setWeightKg(null);
        horse.setAdmittedAt(null);
        horses.save(horse);
        HorseFitnessResponse none = asOwner();
        assertThat(none.admissionWeightKg()).isNull();
        assertThat(none.admissionWeightDate()).isNull();

        horse.setWeightKg(new java.math.BigDecimal("445.5"));
        horses.save(horse);
        HorseFitnessResponse noDate = asOwner();
        assertThat(noDate.admissionWeightKg()).isEqualByComparingTo("445.5");
        assertThat(noDate.admissionWeightDate()).isNull();
        assertThat(noDate.currentWeightSource()).isEqualTo("ADMISSION"); // chưa có cân nào khác, không lỗi dù ngày null
    }

    @Test
    void bothEvaluatedShowsEverything() {
        scenarioAB();
        evaluate(a);
        evaluate(b);

        HorseFitnessResponse r = asOwner();

        assertThat(r.recentSessions()).extracting(s -> s.sessionId()).containsExactly(b.getId(), a.getId());
        assertThat(r.openAlertCount()).isEqualTo(2);
        assertThat(r.currentWeightKg()).isEqualByComparingTo("502.4");
        assertThat(r.weightHistory()).extracting(w -> w.weightKg().toPlainString()).containsExactly("502.4", "491.7");
        assertThat(r.weightChangeKg()).isEqualByComparingTo("10.7");
        assertThat(r.weightChangePct()).isEqualByComparingTo("2.2");
    }

    @Test
    void staffStillSeePendingDataWhileOwnerSeesNone() {
        scenarioAB();

        HorseFitnessResponse staff = asTrainer();

        assertThat(staff.recentSessions()).hasSize(2);
        assertThat(staff.openAlertCount()).isEqualTo(2);
        assertThat(staff.currentWeightKg()).isEqualByComparingTo("502.4");
        assertThat(staff.weightChangeKg()).isEqualByComparingTo("10.7");
        assertThat(dashboardService.fitness(horse.getId(), auth(vet)).recentSessions()).hasSize(2);
        assertThat(dashboardService.fitness(horse.getId(), auth(manager)).openAlertCount()).isEqualTo(2);
        assertThat(dashboardService.fitness(horse.getId(), auth(groom)).currentWeightKg()).isEqualByComparingTo("502.4");
    }

    @Test
    void ownerAndStaffMatchWhenEverythingIsEvaluated() {
        scenarioAB();
        evaluate(a);
        evaluate(b);

        HorseFitnessResponse owner = asOwner();
        HorseFitnessResponse staff = asTrainer();

        assertThat(owner).usingRecursiveComparison().ignoringFields("recentSessions.vitalsRecordedAt")
                .isEqualTo(staff);
    }

    // ---- lọc trước khi phân trang -------------------------------------------------------------------

    @Test
    void tenPendingNewerSessionsDoNotPushOutTwoEvaluatedOnes() {
        TrainingSession old1 = evaluate(done(40));
        TrainingSession old2 = evaluate(done(41));
        for (int i = 1; i <= 10; i++) done(i);

        assertThat(sessions.findEvaluatedDoneOfHorse(horse.getId(), PageRequest.of(0, 10)))
                .extracting(TrainingSession::getId).containsExactly(old1.getId(), old2.getId());
        assertThat(asOwner().recentSessions()).extracting(s -> s.sessionId())
                .containsExactly(old1.getId(), old2.getId());
    }

    @Test
    void moreThanTenEvaluatedSessionsReturnsTheNewestTen() {
        for (int i = 1; i <= 12; i++) evaluate(done(i));

        List<HorseFitnessResponse.SessionFitness> rows = asOwner().recentSessions();

        assertThat(rows).hasSize(10);
        assertThat(rows.get(0).sessionDate()).isEqualTo(today.minusDays(1));
        assertThat(rows.get(9).sessionDate()).isEqualTo(today.minusDays(10));
    }

    @Test
    void nonDoneEvaluatedSessionsAreNotListed() {
        TrainingSession missed = session(plan, today.minusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT,
                SessionStatus.MISSED);
        evaluate(missed);

        assertThat(asOwner().recentSessions()).isEmpty();
    }

    @Test
    void evaluatedBeforeVitalsListsTheSessionWithNullVitalsThenFillsThemIn() {
        TrainingSession s = evaluate(done(1));

        HorseFitnessResponse before = asOwner();
        assertThat(before.recentSessions()).hasSize(1);
        assertThat(before.recentSessions().get(0).rating()).isEqualTo(4);
        assertThat(before.recentSessions().get(0).heartRateBpm()).isNull();
        assertThat(before.recentSessions().get(0).temperatureC()).isNull();
        assertThat(before.recentSessions().get(0).vitalsRecordedAt()).isNull();

        vital(s, 150, "37.9", null);

        HorseFitnessResponse after = asOwner();
        assertThat(after.recentSessions().get(0).heartRateBpm()).isEqualTo(150);
        assertThat(after.recentSessions().get(0).vitalsRecordedAt()).isNotNull();
    }

    @Test
    void failedEvaluationKeepsTheSessionHidden() {
        TrainingSession s = done(1);
        s.setRating(4); // có điểm nhưng chưa có evaluatedAt: lưu đánh giá chưa thành công
        sessions.save(s);
        vital(s, 150, "37.9", "495.0");

        HorseFitnessResponse r = asOwner();

        assertThat(r.recentSessions()).isEmpty();
        assertThat(r.currentWeightKg()).isNull();
    }

    // ---- cân nặng -----------------------------------------------------------------------------------

    @Test
    void oldEvaluatedWeightSurvivesFivePendingWeights() {
        TrainingSession old = evaluate(done(30));
        vital(old, 100, "37.8", "470.0");
        for (int i = 1; i <= 5; i++) vital(done(i), 100, "37.8", String.valueOf(500 + i) + ".0");

        assertThat(vitalSigns.findWeighedOfEvaluatedByHorse(horse.getId(), PageRequest.of(0, 5)))
                .extracting(v -> v.getWeightKg().toPlainString()).containsExactly("470.0");
        HorseWeightService.Summary s = weightService.summaryForOwner(horse);
        assertThat(s.current().weightKg()).isEqualByComparingTo("470.0");
        assertThat(s.history()).hasSize(1);
        assertThat(s.changeKg()).isNull();
    }

    @Test
    void ownerWeightWithOnlyAMedicalExam() {
        medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now().minusDays(3)).severity(Severity.MODERATE)
                .weightKg(new BigDecimal("455.0")).build());
        vital(done(1), 100, "37.8", "520.0"); // buổi đang chờ, không được lộ

        HorseWeightService.Summary s = weightService.summaryForOwner(horse);

        assertThat(s.current().weightKg()).isEqualByComparingTo("455.0");
        assertThat(s.current().source()).isEqualTo(HorseWeightService.Source.MEDICAL_EXAM);
        assertThat(s.changeKg()).isNull();
    }

    @Test
    void ownerWeightWithOnlyTheAdmissionWeight() {
        horse.setWeightKg(new BigDecimal("440.0"));
        horse.setAdmittedAt(today.minusMonths(2));
        horses.save(horse);
        vital(done(1), 100, "37.8", "520.0");

        HorseWeightService.Summary s = weightService.summaryForOwner(horse);

        assertThat(s.current().source()).isEqualTo(HorseWeightService.Source.ADMISSION);
        assertThat(s.current().weightKg()).isEqualByComparingTo("440.0");
    }

    @Test
    void ownerWeightWithNothingAtAllIsEmpty() {
        vital(done(1), 100, "37.8", "520.0");

        HorseWeightService.Summary s = weightService.summaryForOwner(horse);

        assertThat(s.current()).isNull();
        assertThat(s.history()).isEmpty();
        assertThat(s.changeKg()).isNull();
    }

    @Test
    void ownerWeightMergesEvaluatedVitalsWithMedicalExamsAndRecomputesTheChange() {
        medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now().minusDays(10)).severity(Severity.MODERATE)
                .weightKg(new BigDecimal("450.0")).build());
        TrainingSession ok = evaluate(done(2));
        vital(ok, 100, "37.8", "460.0");
        vital(done(1), 100, "37.8", "600.0"); // chờ đánh giá

        HorseWeightService.Summary s = weightService.summaryForOwner(horse);

        assertThat(s.history()).extracting(r -> r.weightKg().toPlainString()).containsExactly("460.0", "450.0");
        assertThat(s.changeKg()).isEqualByComparingTo("10.0");
    }

    @Test
    void summaryForStaffIsUnchangedByEvaluation() {
        vital(done(1), 100, "37.8", "600.0");

        assertThat(weightService.summary(horse).current().weightKg()).isEqualByComparingTo("600.0");
    }

    // ---- cảnh báo -----------------------------------------------------------------------------------

    @Test
    void pendingSessionAlertsAreHiddenUntilEvaluationAndEachCountsOnce() {
        TrainingSession s = done(1);
        VitalSign v = vital(s, 230, "38.0", null);
        alert(v);
        alert(v);

        assertThat(alerts.countOpenOfEvaluatedSessions(horse.getId())).isZero();
        assertThat(asOwner().openAlertCount()).isZero();

        evaluate(s);

        assertThat(alerts.countOpenOfEvaluatedSessions(horse.getId())).isEqualTo(2);
        assertThat(asOwner().openAlertCount()).isEqualTo(2);
    }

    @Test
    void alertHandledWhileWaitingIsNotCounted() {
        TrainingSession s = done(1);
        VitalSign v = vital(s, 230, "38.0", null);
        ThresholdAlert handled = alert(v);
        alert(v);
        handled.setHandledAt(LocalDateTime.now());
        handled.setHandledBy(trainer);
        alerts.save(handled);

        evaluate(s);

        assertThat(asOwner().openAlertCount()).isEqualTo(1);
    }

    @Test
    void alertCountCoversEvaluatedSessionsBeyondTheTenMostRecent() {
        TrainingSession old = evaluate(done(50));
        alert(vital(old, 230, "38.0", null));
        for (int i = 1; i <= 10; i++) evaluate(done(i));

        HorseFitnessResponse r = asOwner();

        assertThat(r.recentSessions()).hasSize(10);
        assertThat(r.openAlertCount()).isEqualTo(1);
    }

    @Test
    void alertOfAnotherHorseIsNotCounted() {
        Horse other = horse("HF2099", "Khác", 5, HealthStatus.ELIGIBLE);
        TrainingPlan otherPlan = plan(other, TrainingPhase.BUILD, today.minusDays(10), today.plusDays(10));
        TrainingSession s = evaluate(session(otherPlan, today.minusDays(1), LocalTime.of(6, 0), 1400,
                SessionIntensity.LIGHT, SessionStatus.DONE));
        alerts.save(ThresholdAlert.builder().vitalSign(vital(s, 230, "38.0", null)).horse(other)
                .metric(AlertMetric.HEART_RATE).value(new BigDecimal("230.0")).threshold(new BigDecimal("220.0")).build());

        assertThat(alerts.countOpenOfEvaluatedSessions(horse.getId())).isZero();
        assertThat(alerts.countOpenOfEvaluatedSessions(other.getId())).isEqualTo(1);
    }
}
