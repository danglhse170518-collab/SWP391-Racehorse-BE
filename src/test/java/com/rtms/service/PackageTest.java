package com.rtms.service;

import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.entity.CostEntry;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.repository.CostEntryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Gói cơ bản / nâng cao: giới hạn buổi tập, đổi gói, phí gói mỗi tháng tính theo số ngày ở trung tâm. */
class PackageTest extends TrainingTestBase {

    @Autowired PackageService packages;
    @Autowired CostEntryRepository costs;
    @Autowired PackageSettings settings;

    @Test
    void basicPackageTrainsOnlyLightOrMediumAndDowngradeWarnsAboutHeavySessions() {
        TrainingPlan plan = basicPlan(horse, LocalDate.now(), LocalDate.now().plusDays(30));
        LocalDate day = LocalDate.now().plusDays(2);
        assertThatThrownBy(() -> TrainingRules.checkPackageIntensity(
                new TrainingRules.Candidate(plan, day, LocalTime.of(7, 0), 1000, SessionIntensity.HEAVY, null)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessageContaining("Nặng");
        TrainingRules.checkPackageIntensity(new TrainingRules.Candidate(plan, day, LocalTime.of(7, 0), 1000, SessionIntensity.MEDIUM, null));

        session(plan, day, LocalTime.of(7, 0), 1000, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        horse.setServicePackage(ServicePackage.ADVANCED);
        packages.change(horse.getId(), ServicePackage.BASIC, auth(manager));
        assertThat(packages.downgradeWarnings(horse)).singleElement().asString().contains("1 buổi tập cường độ Nặng");
    }

    /** Giáo án hợp lệ với gói Cơ bản (mẫu Cơ bản, không có buổi Nặng). */
    private TrainingPlan basicPlan(Horse h, LocalDate start, LocalDate end) {
        TrainingPlan p = TrainingPlan.builder().horse(h).trainer(h.getTrainer()).template(basicTemplate("Nền tảng"))
                .startDate(start).endDate(end).status(PlanStatus.ACTIVE).build();
        p.copyParametersFrom(p.getTemplate(), false);
        return plans.save(p);
    }

    private Throwable downgradeConflict() {
        return org.assertj.core.api.Assertions.catchThrowable(
                () -> packages.change(horse.getId(), ServicePackage.BASIC, auth(manager)));
    }

    @Test
    void downgradeToBasicIsBlockedByAnIncompatibleActivePlanAndListsIt() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        TrainingPlan plan = plan(horse, TrainingPhase.TAPER, LocalDate.now(), LocalDate.now().plusDays(30)); // mẫu Nâng cao, có Nặng 10%

        Throwable e = downgradeConflict();

        assertThat(e).isInstanceOf(com.rtms.exception.ApiException.class);
        var api = (com.rtms.exception.ApiException) e;
        assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
        assertThat(api.getCode()).isEqualTo("PACKAGE_PLAN_CONFLICT");
        assertThat(api.getDetails().toString()).contains("planId=" + plan.getId()).contains("Nặng").contains("Nâng cao");
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.ADVANCED);
    }

    @Test
    void downgradeIsAllowedOnceTheIncompatiblePlanIsClosed() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        TrainingPlan plan = plan(horse, TrainingPhase.PEAK, LocalDate.now(), LocalDate.now().plusDays(30));
        assertThat(statusOf(downgradeConflict())).isEqualTo(HttpStatus.CONFLICT);

        plan.setStatus(PlanStatus.CLOSED);
        plans.saveAndFlush(plan);
        packages.change(horse.getId(), ServicePackage.BASIC, auth(manager));
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.BASIC);
    }

    @Test
    void downgradeIsAllowedOnceThePlanIsEditedToFitBasic() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(30)); // 4 buổi/tuần, mẫu Nâng cao
        assertThat(((com.rtms.exception.ApiException) downgradeConflict()).getDetails().toString()).contains("vượt trần");

        plan.setSessionsPerWeek(3);
        plan.setTemplate(basicTemplate("Nền tảng"));
        plans.saveAndFlush(plan);
        packages.change(horse.getId(), ServicePackage.BASIC, auth(manager));
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.BASIC);
    }

    @Test
    void downgradeIsAllowedWithACompatiblePlanAndIgnoresExpiredOnes() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        basicPlan(horse, LocalDate.now(), LocalDate.now().plusDays(30));
        plan(horse, TrainingPhase.PEAK, LocalDate.now().minusDays(40), LocalDate.now().minusDays(10)); // đã quá hạn
        packages.change(horse.getId(), ServicePackage.BASIC, auth(manager));
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.BASIC);
    }

    @Test
    void upgradeToAdvancedLeavesPlansUnchanged() {
        horse.setServicePackage(ServicePackage.BASIC);
        TrainingPlan plan = basicPlan(horse, LocalDate.now(), LocalDate.now().plusDays(30));
        packages.change(horse.getId(), ServicePackage.ADVANCED, auth(manager));
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.ADVANCED);
        var after = plans.findById(plan.getId()).orElseThrow();
        assertThat(after.getHeavyPct()).isZero();
        assertThat(after.getSessionsPerWeek()).isEqualTo(plan.getSessionsPerWeek());
        assertThat(after.getStatus()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Autowired RoutineExamService routineExams;

    @Test
    void routineExamFeeIsTrackedInternallyAndNotBilledToTheOwnerUnderEitherPackage() {
        var request = new com.rtms.dto.request.RoutineExamRequest(HealthStatus.ELIGIBLE, new BigDecimal("450"), null, null, null,
                new BigDecimal("50000"), null, null);
        for (ServicePackage pkg : ServicePackage.values()) {
            horse.setServicePackage(pkg);
            var exam = routineExams.record(horse.getId(), auth(vet), request);
            assertThat(costs.findBySourceTypeAndSourceId("EXAM", exam.id())).singleElement()
                    .satisfies(c -> assertThat(c.getCategory().billedUnderPackage()).isFalse());
        }
    }

    @Autowired TrainingSessionPresenter presenter;
    @Autowired WeeklyReportService weeklyReports;
    @Autowired com.rtms.repository.SessionVideoRepository videos;

    @Test
    void evaluationVideosAreForAdvancedOwnersOnlyWhileStaffAlwaysSeeThem() {
        horse.setOwner(owner);
        var plan = plan(horse, TrainingPhase.BUILD, LocalDate.now().minusDays(3), LocalDate.now().plusDays(10));
        var s = session(plan, LocalDate.now().minusDays(1), java.time.LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        s.setEvaluatedAt(java.time.LocalDateTime.now());
        s.setRating(4);
        s.getVideos().add(videos.save(com.rtms.entity.SessionVideo.builder().session(s).videoUrl("https://v.test/a.mp4")
                .uploadedAt(java.time.LocalDateTime.now()).build()));

        horse.setServicePackage(ServicePackage.BASIC);
        var basicView = presenter.one(s, auth(owner));
        assertThat(basicView.videoUrls()).isEmpty();
        assertThat(basicView.videosLocked()).isTrue();
        assertThat(basicView.rating()).isEqualTo(4);
        assertThat(presenter.one(s, auth(trainer)).videoUrls()).containsExactly("https://v.test/a.mp4");

        horse.setServicePackage(ServicePackage.ADVANCED);
        var advancedView = presenter.one(s, auth(owner));
        assertThat(advancedView.videoUrls()).containsExactly("https://v.test/a.mp4");
        assertThat(advancedView.videosLocked()).isFalse();
    }

    @Test
    void weeklyReportIsForAdvancedOwnersAndSumsTheWeek() {
        horse.setOwner(owner);
        LocalDate monday = TrainingRules.weekStart(LocalDate.now());
        var plan = plan(horse, TrainingPhase.BUILD, monday.minusDays(1), monday.plusDays(10));
        var a = session(plan, monday, java.time.LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        a.setRating(4);
        a.setEvaluatedAt(java.time.LocalDateTime.now());
        var b = session(plan, monday.plusDays(2), java.time.LocalTime.of(6, 0), 1600, SessionIntensity.MEDIUM, SessionStatus.DONE);
        b.setRating(2);
        b.setEvaluatedAt(java.time.LocalDateTime.now());
        session(plan, monday.plusDays(4), java.time.LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.CANCELED);

        horse.setServicePackage(ServicePackage.BASIC);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> weeklyReports.report(horse.getId(), monday, auth(owner)))
                .isInstanceOf(com.rtms.exception.ApiException.class).hasMessageContaining("gói nâng cao")
                .satisfies(e -> assertThat(((com.rtms.exception.ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(weeklyReports.report(horse.getId(), monday, auth(manager)).sessionsDone()).isEqualTo(2);

        horse.setServicePackage(ServicePackage.ADVANCED);
        var report = weeklyReports.report(horse.getId(), monday.plusDays(3), auth(owner));
        assertThat(report.weekStart()).isEqualTo(monday);
        assertThat(report.sessionsDone()).isEqualTo(2);
        assertThat(report.sessionsCanceled()).isEqualTo(1);
        assertThat(report.distanceDoneM()).isEqualTo(2800);
        assertThat(report.lightDone()).isEqualTo(1);
        assertThat(report.mediumDone()).isEqualTo(1);
        assertThat(report.averageRating()).isEqualTo(3.0);
    }

    @Autowired RoutineExamScheduleService routineSchedule;

    @Test
    void basicPackageGetsARoutineExamAtMostOnceEveryFourWeeks() {
        var request = new com.rtms.dto.request.RoutineExamRequest(HealthStatus.ELIGIBLE, new BigDecimal("450"), null, null, null,
                null, null, null);
        routineExams.record(horse.getId(), auth(vet), request);
        LocalDate today = LocalDate.now();
        horse.setServicePackage(ServicePackage.BASIC);
        assertThat(routineSchedule.basicNotDue(horse, today.plusDays(14))).isTrue();
        assertThat(routineSchedule.basicNotDue(horse, today.plusDays(28))).isFalse();
        horse.setServicePackage(ServicePackage.ADVANCED);
        assertThat(routineSchedule.basicNotDue(horse, today.plusDays(14))).isFalse();
    }

    @Test
    void basicPackageAllowsAtMostThreeSessionsAWeek() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(30));
        LocalDate monday = TrainingRules.weekStart(LocalDate.now().plusWeeks(1));
        List<TrainingSession> week = List.of(
                session(plan, monday, LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED),
                session(plan, monday.plusDays(1), LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED),
                session(plan, monday.plusDays(2), LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE));
        var fourth = new TrainingRules.Candidate(plan, monday.plusDays(3), LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, null);
        assertThatThrownBy(() -> TrainingRules.checkPackageWeekly(fourth, week, 3))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        week.get(0).setStatus(SessionStatus.CANCELED);
        TrainingRules.checkPackageWeekly(fourth, week, 3);
    }

    @Test
    void managerChangesPackageAndOwnerIsTold() {
        assertThat(horse.effectivePackage()).isEqualTo(ServicePackage.ADVANCED);
        packages.change(horse.getId(), ServicePackage.BASIC, auth(manager));
        assertThat(horse.getServicePackage()).isEqualTo(ServicePackage.BASIC);
        assertThat(titlesOf(owner)).contains("Đổi gói dịch vụ");
        assertThatThrownBy(() -> packages.change(horse.getId(), ServicePackage.BASIC, auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void monthlyFeeIsProratedByDaysAtTheCenterAndChargedOnce() {
        YearMonth month = YearMonth.now();
        int len = month.lengthOfMonth();
        horse.setServicePackage(ServicePackage.BASIC);
        horse.setAdmittedAt(month.atDay(10));
        Horse leaving = horse("HPK02", "Rời giữa tháng", 4, HealthStatus.ELIGIBLE);
        leaving.setServicePackage(ServicePackage.ADVANCED);
        leaving.setAdmittedAt(month.minusMonths(2).atDay(1));
        leaving.setDepartedAt(month.atDay(5));
        leaving.setLifeStatus(LifeStatus.SOLD);

        packages.charge(month);
        BigDecimal basic = settings.monthlyFee(ServicePackage.BASIC).multiply(BigDecimal.valueOf(len - 9))
                .divide(BigDecimal.valueOf(len), 0, RoundingMode.HALF_UP);
        BigDecimal advanced = settings.monthlyFee(ServicePackage.ADVANCED).multiply(BigDecimal.valueOf(5))
                .divide(BigDecimal.valueOf(len), 0, RoundingMode.HALF_UP);
        assertThat(costs.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId()))
                .singleElement().satisfies(c -> {
                    assertThat(c.getAmount()).isEqualByComparingTo(basic);
                    assertThat(c.getCategory()).isEqualTo(CostCategory.TRAINING);
                    assertThat(c.getCategory().billedUnderPackage()).isTrue();
                });
        assertThat(costs.findBySourceTypeAndSourceId(PackageService.SOURCE, leaving.getId()))
                .extracting(CostEntry::getAmount).singleElement().satisfies(a -> assertThat(a).isEqualByComparingTo(advanced));

        packages.charge(month);
        assertThat(costs.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId())).hasSize(1);
        assertThat(CostCategory.FEED.billedUnderPackage()).isFalse();
    }
}
