package com.rtms.service;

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
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(30));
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

    @Autowired RoutineExamService routineExams;

    @Test
    void routineExamFeeIsIncludedInAdvancedButChargedForBasic() {
        var request = new com.rtms.dto.request.RoutineExamRequest(HealthStatus.ELIGIBLE, new BigDecimal("450"), null, null, null,
                new BigDecimal("50000"), null, null);
        horse.setServicePackage(ServicePackage.ADVANCED);
        var advanced = routineExams.record(horse.getId(), auth(vet), request);
        assertThat(costs.findBySourceTypeAndSourceId("EXAM", advanced.id())).isEmpty();

        horse.setServicePackage(ServicePackage.BASIC);
        var basic = routineExams.record(horse.getId(), auth(vet), request);
        assertThat(costs.findBySourceTypeAndSourceId("EXAM", basic.id())).singleElement()
                .satisfies(c -> assertThat(c.getAmount()).isEqualByComparingTo("50000"));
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
