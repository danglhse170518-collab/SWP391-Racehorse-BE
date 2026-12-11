package com.rtms.service;

import com.rtms.dto.response.HorseFitnessResponse;
import com.rtms.dto.response.TrainingDashboardResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.TrainingLock;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 02 – bảng tổng quan huấn luyện và thể trạng huấn luyện của ngựa. */
class TrainingDashboardTest extends TrainingTestBase {

    @Autowired TrainingDashboardService dashboardService;

    private final LocalDate today = LocalDate.now();
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(10), today.plusDays(30));
    }

    private TrainingLock lock(Horse h, String reason, LocalDateTime liftedAt) {
        return locks.save(TrainingLock.builder().horse(h).record(record(h)).placedBy(vet).placedAt(hoursAgo(24))
                .reason(reason).liftedAt(liftedAt).build());
    }

    private VitalSign vital(TrainingSession s, int hr, String temp, LocalDateTime at) {
        return vitalSigns.save(VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(hr)
                .temperatureC(new BigDecimal(temp)).recordedAt(at).build());
    }

    private ThresholdAlert alert(VitalSign v, Horse h) {
        return alerts.save(ThresholdAlert.builder().vitalSign(v).horse(h).metric(AlertMetric.HEART_RATE)
                .value(new BigDecimal("230.0")).threshold(new BigDecimal("220.0")).build());
    }

    @Test
    void dashboardListsTodaySessionsAndOnlyOpenAlerts() {
        TrainingSession todays = session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan, today.plusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession done = session(plan, today.minusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.HEAVY, SessionStatus.DONE);
        ThresholdAlert open = alert(vital(done, 230, "38.0", hoursAgo(5)), horse);
        ThresholdAlert handled = alert(vital(done, 231, "38.0", hoursAgo(6)), horse);
        handled.setHandledAt(LocalDateTime.now());
        handled.setHandledBy(trainer);
        alerts.save(handled);

        TrainingDashboardResponse r = dashboardService.dashboard(auth(trainer));

        assertThat(r.date()).isEqualTo(today);
        assertThat(r.todaySessions()).extracting(s -> s.id()).containsExactly(todays.getId());
        assertThat(r.openAlertCount()).isEqualTo(1);
        assertThat(r.openAlerts()).extracting(a -> a.id()).containsExactly(open.getId());
    }

    @Test
    void dashboardWithNothingScheduledIsEmpty() {
        TrainingDashboardResponse r = dashboardService.dashboard(auth(manager));
        assertThat(r.todaySessions()).isEmpty();
        assertThat(r.openAlerts()).isEmpty();
        assertThat(r.openAlertCount()).isZero();
        assertThat(r.restrictedHorses()).isEmpty();
    }

    @Test
    void dashboardListsLockedInjuredAndQuarantinedHorsesOnly() {
        Horse injured = horse("HF2002", "Bão Tố", 5, HealthStatus.INJURED);
        Horse quarantine = horse("HF2003", "Mây Trắng", 5, HealthStatus.QUARANTINE);
        Horse flagged = horse("HF2004", "Gió Núi", 5, HealthStatus.ELIGIBLE);
        flagged.setTrainingLocked(true);
        horses.save(flagged);
        Horse withLockRow = horse("HF2005", "Lửa Rừng", 5, HealthStatus.MONITORING);
        lock(withLockRow, "Chấn thương nhẹ", null);
        Horse lifted = horse("HF2006", "Sương Mai", 5, HealthStatus.ELIGIBLE);
        lock(lifted, "Đã gỡ", LocalDateTime.now());

        TrainingDashboardResponse r = dashboardService.dashboard(auth(trainer));

        assertThat(r.restrictedHorses()).extracting(h -> h.code())
                .containsExactlyInAnyOrder("HF2002", "HF2003", "HF2004", "HF2005");
        assertThat(r.restrictedHorses()).filteredOn(h -> h.code().equals("HF2005")).singleElement()
                .satisfies(h -> assertThat(h.trainingLocked()).isTrue());
        assertThat(r.restrictedHorses()).filteredOn(h -> h.code().equals("HF2002")).singleElement()
                .satisfies(h -> assertThat(h.trainingLocked()).isFalse());
    }

    @Test
    void fitnessShowsRecentDoneSessionsWithLatestVitalsAndRatings() {
        TrainingSession a = session(plan, today.minusDays(3), LocalTime.of(6, 0), 1400, SessionIntensity.HEAVY, SessionStatus.DONE);
        a.setRating(4);
        a.setTrainerComment("Tốt");
        sessions.save(a);
        vital(a, 150, "37.8", hoursAgo(50));
        vital(a, 160, "38.0", hoursAgo(48));
        TrainingSession b = session(plan, today.minusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        session(plan, today.minusDays(2), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.MISSED);
        session(plan, today.plusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        alert(vital(a, 230, "38.0", hoursAgo(1)), horse);

        HorseFitnessResponse r = dashboardService.fitness(horse.getId(), auth(trainer));

        assertThat(r.horseCode()).isEqualTo("HF2001");
        assertThat(r.openAlertCount()).isEqualTo(1);
        assertThat(r.trainingLocked()).isFalse();
        assertThat(r.recentSessions()).extracting(s -> s.sessionId()).containsExactly(b.getId(), a.getId());
        HorseFitnessResponse.SessionFitness withVitals = r.recentSessions().get(1);
        assertThat(withVitals.rating()).isEqualTo(4);
        assertThat(withVitals.trainerComment()).isEqualTo("Tốt");
        assertThat(withVitals.heartRateBpm()).isEqualTo(230);
        assertThat(r.recentSessions().get(0).heartRateBpm()).isNull();
    }

    @Test
    void fitnessIsLimitedToTenSessions() {
        for (int i = 1; i <= 12; i++) {
            session(plan, today.minusDays(i), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        }
        assertThat(dashboardService.fitness(horse.getId(), auth(vet)).recentSessions()).hasSize(10);
    }

    @Test
    void fitnessReportsAnOpenLock() {
        lock(horse, "Khám", null);
        assertThat(dashboardService.fitness(horse.getId(), auth(trainer)).trainingLocked()).isTrue();
    }

    @Test
    void fitnessOfUnknownHorseIsNotFound() {
        assertThatThrownBy(() -> dashboardService.fitness(999999L, auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void ownerAndGroomOnlySeeTheirOwnHorse() {
        assertThat(dashboardService.fitness(horse.getId(), auth(owner)).horseId()).isEqualTo(horse.getId());
        assertThat(dashboardService.fitness(horse.getId(), auth(groom)).horseId()).isEqualTo(horse.getId());
        assertThatThrownBy(() -> dashboardService.fitness(horse.getId(), auth(otherGroom)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
        User stranger = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> dashboardService.fitness(horse.getId(), auth(stranger)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    // ---- cân nặng (change training-weight-display) -------------------------------------------------

    @Test
    void fitnessShowsCurrentWeightHistoryAndChange() {
        medicalRecords.save(com.rtms.entity.MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now().minusDays(20)).severity(Severity.MODERATE)
                .weightKg(new BigDecimal("450.0")).build());
        medicalRecords.save(com.rtms.entity.MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(LocalDateTime.now().minusDays(5)).severity(Severity.MODERATE)
                .weightKg(new BigDecimal("441.0")).build());

        HorseFitnessResponse r = dashboardService.fitness(horse.getId(), auth(trainer));

        assertThat(r.currentWeightKg()).isEqualByComparingTo("441.0");
        assertThat(r.currentWeightSource()).isEqualTo("MEDICAL_EXAM");
        assertThat(r.weightChangeKg()).isEqualByComparingTo("-9.0");
        assertThat(r.weightChangePct()).isEqualByComparingTo("-2.0");
        assertThat(r.weightHistory()).extracting(w -> w.weightKg().toPlainString()).containsExactly("441.0", "450.0");
    }

    @Test
    void fitnessWithASingleWeightHasNoChange() {
        horse.setWeightKg(new BigDecimal("440.0"));
        horse.setAdmittedAt(today.minusMonths(1));
        horses.save(horse);

        HorseFitnessResponse r = dashboardService.fitness(horse.getId(), auth(vet));

        assertThat(r.currentWeightKg()).isEqualByComparingTo("440.0");
        assertThat(r.currentWeightSource()).isEqualTo("ADMISSION");
        assertThat(r.weightChangeKg()).isNull();
        assertThat(r.weightChangePct()).isNull();
    }

    @Test
    void fitnessWithoutAnyWeightLeavesTheWeightFieldsEmpty() {
        HorseFitnessResponse r = dashboardService.fitness(horse.getId(), auth(trainer));

        assertThat(r.currentWeightKg()).isNull();
        assertThat(r.weightHistory()).isEmpty();
    }

    @Test
    void anotherOwnerCannotSeeTheWeight() {
        horse.setWeightKg(new BigDecimal("440.0"));
        horses.save(horse);
        User stranger = user("owner3@flow2.test", RoleCode.HORSE_OWNER);

        assertThatThrownBy(() -> dashboardService.fitness(horse.getId(), auth(stranger)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
