package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Flow 02 – các job nền: buổi bỏ lỡ (23:59), độ phủ giáo án (07:00), khoá huấn luyện. */
class TrainingJobsTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired TrainingJobs jobs;
    @Autowired TrainingCoverageService coverageService;

    private final LocalDate today = TODAY;
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, today.minusDays(30), today.plusDays(30));
    }

    private TrainingSession planned(LocalDate date) {
        return session(plan, date, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
    }

    private SessionStatus statusOf(TrainingSession s) {
        return sessions.findById(s.getId()).orElseThrow().getStatus();
    }

    private long missedTitles(String horseName) {
        return titlesOf(trainer).stream().filter(t -> t.equals("Ngựa " + horseName + " bỏ lỡ buổi tập liên tiếp")).count();
    }

    // ---- buổi bỏ lỡ ----------------------------------------------------------------------------------

    @Test
    void unstartedSessionsOfTodayAndEarlierBecomeMissed() {
        TrainingSession todays = planned(today);
        TrainingSession old = planned(today.minusDays(3));
        TrainingSession future = planned(today.plusDays(1));
        TrainingSession done = session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        TrainingSession canceled = session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.CANCELED);

        int n = sessionService.markMissed(today);

        assertThat(n).isEqualTo(2);
        assertThat(statusOf(todays)).isEqualTo(SessionStatus.MISSED);
        assertThat(statusOf(old)).isEqualTo(SessionStatus.MISSED);
        assertThat(statusOf(future)).isEqualTo(SessionStatus.PLANNED);
        assertThat(statusOf(done)).isEqualTo(SessionStatus.DONE);
        assertThat(statusOf(canceled)).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void runningTheMarkerAgainChangesNothing() {
        planned(today);
        assertThat(sessionService.markMissed(today)).isEqualTo(1);
        assertThat(sessionService.markMissed(today)).isZero();
    }

    @Test
    void twoMissedInARowAsksTheTrainerToReschedule() {
        session(plan, today.minusDays(5), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        planned(today.minusDays(1));
        planned(today);

        sessionService.markMissed(today);

        assertThat(missedTitles(horse.getName())).isEqualTo(1);
        assertThat(titlesOf(otherTrainer)).isEmpty();
    }

    @Test
    void aSingleMissedSessionAfterADoneOneAsksNothing() {
        session(plan, today.minusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        planned(today);

        sessionService.markMissed(today);

        assertThat(missedTitles(horse.getName())).isZero();
    }

    @Test
    void aDoneSessionBetweenTwoMissedOnesBreaksTheStreak() {
        session(plan, today.minusDays(3), null, 1200, SessionIntensity.LIGHT, SessionStatus.MISSED);
        session(plan, today.minusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        planned(today);

        sessionService.markMissed(today);

        assertThat(missedTitles(horse.getName())).isZero();
    }

    @Test
    void theRescheduleRequestIsNotRepeatedTheSameDay() {
        session(plan, today.minusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.MISSED);
        planned(today.minusDays(1));
        sessionService.markMissed(today);
        assertThat(missedTitles(horse.getName())).isEqualTo(1);

        planned(today);
        sessionService.markMissed(today);
        assertThat(missedTitles(horse.getName())).isEqualTo(1);
    }

    @Test
    void streaksAreCountedPerHorse() {
        Horse other = horse("HF2050", "Ngựa Khác", 5, HealthStatus.ELIGIBLE);
        TrainingPlan otherPlan = plan(other, TrainingPhase.BASE, today.minusDays(30), today.plusDays(30));
        session(otherPlan, today.minusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        session(otherPlan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        planned(today.minusDays(1));
        planned(today);

        sessionService.markMissed(today);

        assertThat(missedTitles(horse.getName())).isEqualTo(1);
        assertThat(missedTitles(other.getName())).isZero();
    }

    @Test
    void theNightlyJobMarksTodayAndTheStartupCatchUpOnlyMarksOlderDays() {
        TrainingSession todays = planned(today);
        TrainingSession old = planned(today.minusDays(4));

        jobs.catchUp();
        assertThat(statusOf(old)).isEqualTo(SessionStatus.MISSED);
        assertThat(statusOf(todays)).isEqualTo(SessionStatus.PLANNED);

        jobs.markMissed();
        assertThat(statusOf(todays)).isEqualTo(SessionStatus.MISSED);
    }

    // ---- độ phủ giáo án (07:00) ----------------------------------------------------------------------

    /** Ngựa Đủ điều kiện, được trainer phụ trách, giáo án gần nhất kết thúc cách hôm nay {@code daysAgo} ngày. */
    private Horse horseWhosePlanEnded(String code, int daysAgo) {
        Horse h = horse(code, "Ngựa " + code, 5, HealthStatus.ELIGIBLE);
        plan(h, TrainingPhase.BASE, today.minusDays(daysAgo + 20), today.minusDays(daysAgo));
        return h;
    }

    private long titlesLike(com.rtms.entity.User u, String part) {
        return titlesOf(u).stream().filter(t -> t.contains(part)).count();
    }

    @Test
    void horseWithoutAPlanForThreeDaysAlertsItsTrainerAndTheManager() {
        horseWhosePlanEnded("HF2060", 3);

        var result = coverageService.check(today);

        assertThat(result.horsesWithoutPlan()).isEqualTo(1);
        assertThat(titlesLike(trainer, "HF2060")).isEqualTo(1);
        assertThat(titlesLike(manager, "HF2060")).isEqualTo(1);
        assertThat(titlesLike(otherTrainer, "HF2060")).isZero();
    }

    @Test
    void twoDaysWithoutAPlanIsStillFine() {
        horseWhosePlanEnded("HF2061", 2);
        assertThat(coverageService.check(today).horsesWithoutPlan()).isZero();
        assertThat(titlesLike(trainer, "HF2061")).isZero();
    }

    @Test
    void horseThatNeverHadAPlanIsCountedFromItsAdmissionDate() {
        Horse recent = horse("HF2062", "Mới Nhập", 5, HealthStatus.ELIGIBLE);
        recent.setAdmittedAt(today.minusDays(2));
        Horse older = horse("HF2063", "Nhập Lâu", 5, HealthStatus.ELIGIBLE);
        older.setAdmittedAt(today.minusDays(10));

        var result = coverageService.check(today);

        assertThat(result.horsesWithoutPlan()).isEqualTo(1);
        assertThat(titlesOf(trainer).stream().anyMatch(t -> t.contains("Nhập Lâu"))).isTrue();
        assertThat(titlesOf(trainer).stream().anyMatch(t -> t.contains("Mới Nhập"))).isFalse();
    }

    @Test
    void theSecondRunOfTheSameDayDoesNotNotifyAgain() {
        horseWhosePlanEnded("HF2064", 5);
        coverageService.check(today);
        var again = coverageService.check(today);

        assertThat(again.horsesWithoutPlan()).isZero();
        assertThat(titlesLike(trainer, "HF2064")).isEqualTo(1);
        assertThat(titlesLike(manager, "HF2064")).isEqualTo(1);
    }

    @Test
    void sickMonitoredOrLockedHorsesAreNotReportedAsMissingAPlan() {
        for (HealthStatus status : new HealthStatus[]{HealthStatus.INJURED, HealthStatus.QUARANTINE, HealthStatus.MONITORING}) {
            Horse h = horse("HF207" + status.ordinal(), "Ngựa " + status, 5, status);
            h.setAdmittedAt(today.minusDays(30));
        }
        Horse flagged = horse("HF2075", "Khoá Cờ", 5, HealthStatus.ELIGIBLE);
        flagged.setAdmittedAt(today.minusDays(30));
        flagged.setTrainingLocked(true);
        Horse withRecord = horse("HF2076", "Khoá Bản Ghi", 5, HealthStatus.ELIGIBLE);
        withRecord.setAdmittedAt(today.minusDays(30));
        locks.save(com.rtms.entity.TrainingLock.builder().horse(withRecord).record(record(withRecord)).placedBy(vet)
                .placedAt(java.time.LocalDateTime.now()).reason("Sốt").build());

        assertThat(coverageService.check(today).horsesWithoutPlan()).isZero();
    }

    @Test
    void aPlanEndingInThreeDaysRemindsTheTrainer() {
        Horse h = horse("HF2080", "Sắp Hết Hạn", 5, HealthStatus.ELIGIBLE);
        plan(h, TrainingPhase.BASE, today.minusDays(20), today.plusDays(3));
        Horse notYet = horse("HF2081", "Còn Lâu", 5, HealthStatus.ELIGIBLE);
        plan(notYet, TrainingPhase.BASE, today.minusDays(20), today.plusDays(4));
        Horse tooLate = horse("HF2082", "Quá Sát", 5, HealthStatus.ELIGIBLE);
        plan(tooLate, TrainingPhase.BASE, today.minusDays(20), today.plusDays(2));
        TrainingPlan closed = plan(horse("HF2083", "Đã Đóng", 5, HealthStatus.ELIGIBLE), TrainingPhase.BASE,
                today.minusDays(20), today.plusDays(3));
        closed.setStatus(PlanStatus.CLOSED);

        var result = coverageService.check(today);

        assertThat(result.plansEndingSoon()).isEqualTo(1);
        assertThat(titlesLike(trainer, "Sắp Hết Hạn")).isEqualTo(1);
        assertThat(titlesLike(trainer, "Còn Lâu")).isZero();
        assertThat(titlesLike(trainer, "Đã Đóng")).isZero();
        assertThat(coverageService.check(today).plansEndingSoon()).isZero();
    }

    @Test
    void aPlanWithoutPhaseStillRemindsAndNamesThePlan() {
        Horse h = horse("HF2085", "Không Giai Đoạn", 5, HealthStatus.ELIGIBLE);
        TrainingPlan p = plan(h, TrainingPhase.BASE, today.minusDays(20), today.plusDays(3));
        p.setPhase(null); // giáo án tạo từ mẫu không có giai đoạn
        plans.saveAndFlush(p);

        assertThat(coverageService.check(today).plansEndingSoon()).isEqualTo(1);
        assertThat(titlesLike(trainer, "Không Giai Đoạn")).isEqualTo(1);
    }

    @Test
    void theMorningJobRunsCoverageAndTheLockSweep() {
        horseWhosePlanEnded("HF2090", 4);
        horse.setTrainingLocked(true);
        TrainingSession heavy = session(plan, today.plusDays(2), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);

        jobs.checkCoverage();

        assertThat(titlesLike(trainer, "HF2090")).isEqualTo(1);
        assertThat(statusOf(heavy)).isEqualTo(SessionStatus.CANCELED);
    }

    // ---- khoá huấn luyện: tạm chặn buổi Vừa/Nặng ----------------------------------------------------------

    @Test
    void lockCancelsFutureMediumAndHeavyButKeepsLightOnes() {
        TrainingSession h1 = session(plan, today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        TrainingSession h2 = session(plan, today.plusDays(3), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        TrainingSession m1 = session(plan, today.plusDays(5), null, 1500, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        TrainingSession l1 = session(plan, today.plusDays(2), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        TrainingSession l2 = session(plan, today.plusDays(4), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        horse.setTrainingLocked(true);
        int blocked = sessionService.cancelDemandingSessions(horse.getId(), "Đau gân chân trước");

        assertThat(blocked).isEqualTo(3);
        for (TrainingSession s : new TrainingSession[]{h1, h2, m1}) {
            assertThat(statusOf(s)).isEqualTo(SessionStatus.CANCELED);
            assertThat(sessions.findById(s.getId()).orElseThrow().getCancelReason()).isEqualTo("Đau gân chân trước");
        }
        assertThat(statusOf(l1)).isEqualTo(SessionStatus.PLANNED);
        assertThat(statusOf(l2)).isEqualTo(SessionStatus.PLANNED);
        assertThat(titlesLike(trainer, "Khoá huấn luyện")).isEqualTo(1);
        assertThat(notifications.findByUser_IdOrderByIdDesc(trainer.getId(), org.springframework.data.domain.PageRequest.of(0, 5))
                .getContent().get(0).getContent()).contains("3 buổi tập");
    }

    @Test
    void lockLeavesPastDoneAndOtherHorsesAlone() {
        TrainingSession past = session(plan, today.minusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        TrainingSession done = session(plan, today, null, 1500, SessionIntensity.HEAVY, SessionStatus.DONE);
        TrainingSession todays = session(plan, today, null, 1500, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        Horse other = horse("HF2091", "Ngựa Khác", 5, HealthStatus.ELIGIBLE);
        TrainingSession otherHeavy = session(plan(other, TrainingPhase.BASE, today.minusDays(1), today.plusDays(10)),
                today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);

        horse.setTrainingLocked(true);
        assertThat(sessionService.cancelDemandingSessions(horse.getId(), "Sốt")).isEqualTo(1);

        assertThat(statusOf(todays)).isEqualTo(SessionStatus.CANCELED);
        assertThat(statusOf(past)).isEqualTo(SessionStatus.PLANNED);
        assertThat(statusOf(done)).isEqualTo(SessionStatus.DONE);
        assertThat(statusOf(otherHeavy)).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void nothingToBlockMeansNoNotification() {
        session(plan, today.plusDays(1), null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        horse.setTrainingLocked(true);
        assertThat(sessionService.cancelDemandingSessions(horse.getId(), "Sốt")).isZero();
        assertThat(titlesLike(trainer, "Khoá huấn luyện")).isZero();
    }

    @Test
    void theAssignedGroomIsToldAboutEachCanceledSession() {
        TrainingSession heavy = session(plan, today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        heavy.setGroom(groom);

        horse.setTrainingLocked(true);
        sessionService.cancelDemandingSessions(horse.getId(), "Sốt");

        assertThat(titlesOf(groom)).contains("Buổi tập đã bị huỷ");
    }

    @Test
    void theSweepCoversHorsesLockedByFlagOrByAnOpenRecordAndSkipsTheRest() {
        horse.setTrainingLocked(true);
        TrainingSession byFlag = session(plan, today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);

        Horse recorded = horse("HF2092", "Khoá Bản Ghi", 5, HealthStatus.ELIGIBLE);
        locks.save(com.rtms.entity.TrainingLock.builder().horse(recorded).record(record(recorded)).placedBy(vet)
                .placedAt(java.time.LocalDateTime.now()).reason("Đau").build());
        TrainingSession byRecord = session(plan(recorded, TrainingPhase.BASE, today.minusDays(1), today.plusDays(10)),
                today.plusDays(1), null, 1500, SessionIntensity.MEDIUM, SessionStatus.PLANNED);

        Horse free = horse("HF2093", "Tự Do", 5, HealthStatus.ELIGIBLE);
        TrainingSession unlocked = session(plan(free, TrainingPhase.BASE, today.minusDays(1), today.plusDays(10)),
                today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);

        Horse lifted = horse("HF2094", "Đã Gỡ Khoá", 5, HealthStatus.ELIGIBLE);
        locks.save(com.rtms.entity.TrainingLock.builder().horse(lifted).record(record(lifted)).placedBy(vet)
                .placedAt(java.time.LocalDateTime.now().minusDays(3)).reason("Đau").liftedBy(vet)
                .liftedAt(java.time.LocalDateTime.now().minusDays(1)).build());
        TrainingSession afterLift = session(plan(lifted, TrainingPhase.RECOVERY, today.minusDays(1), today.plusDays(10)),
                today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);

        assertThat(sessionService.cancelDemandingSessionsOfLockedHorses()).isEqualTo(2);

        assertThat(statusOf(byFlag)).isEqualTo(SessionStatus.CANCELED);
        assertThat(statusOf(byRecord)).isEqualTo(SessionStatus.CANCELED);
        assertThat(statusOf(unlocked)).isEqualTo(SessionStatus.PLANNED);
        assertThat(statusOf(afterLift)).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void theSweepWorksWhenNoHorseHasAnOpenLockRecord() {
        TrainingSession s = session(plan, today.plusDays(1), null, 1500, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        assertThat(sessionService.cancelDemandingSessionsOfLockedHorses()).isZero();
        assertThat(statusOf(s)).isEqualTo(SessionStatus.PLANNED);
    }
}
