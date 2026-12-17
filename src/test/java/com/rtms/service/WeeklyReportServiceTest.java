package com.rtms.service;

import com.rtms.dto.response.WeeklyReportResponse;
import com.rtms.entity.ThresholdAlert;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Báo cáo tuần: chủ ngựa chỉ thấy buổi đã đánh giá; nhân sự thấy mọi buổi DONE; tuần mặc định theo clock. */
class WeeklyReportServiceTest extends TrainingTestBase {

    @Autowired WeeklyReportService service;

    private TrainingPlan plan;
    private TrainingSession unevaluated;

    @BeforeEach
    void setUp() {
        horse.setServicePackage(ServicePackage.ADVANCED);
        horse.setWeightKg(new BigDecimal("480.0"));
        horses.save(horse);
        plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(30), TODAY.plusDays(30));
        unevaluated = session(plan, TODAY.minusDays(1), LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        VitalSign v = vitalSigns.save(VitalSign.builder().session(unevaluated).recordedBy(vet).heartRateBpm(230)
                .temperatureC(new BigDecimal("40.1")).weightKg(new BigDecimal("500.0")).build());
        alerts.save(ThresholdAlert.builder().vitalSign(v).horse(horse).metric(AlertMetric.HEART_RATE)
                .value(new BigDecimal("230.0")).threshold(new BigDecimal("220.0")).build());
    }

    private void evaluate() {
        unevaluated.setRating(4);
        unevaluated.setEvaluatedAt(LocalDateTime.now());
        sessions.save(unevaluated);
    }

    @Test
    void ownerDoesNotSeeUnevaluatedSession() {
        WeeklyReportResponse r = service.report(horse.getId(), null, auth(owner));
        assertThat(r.sessionsDone()).isZero();
        assertThat(r.distanceDoneM()).isZero();
        assertThat(r.lightDone()).isZero();
        assertThat(r.averageRating()).isNull();
        assertThat(r.vitalsRecorded()).isZero();
        assertThat(r.maxHeartRateBpm()).isNull();
        assertThat(r.maxTemperatureC()).isNull();
        assertThat(r.thresholdAlerts()).isZero();
        assertThat(r.weightKg()).isEqualByComparingTo("480.0");
    }

    @Test
    void ownerSeesSessionOnceEvaluated() {
        evaluate();
        WeeklyReportResponse r = service.report(horse.getId(), null, auth(owner));
        assertThat(r.sessionsDone()).isEqualTo(1);
        assertThat(r.distanceDoneM()).isEqualTo(1400);
        assertThat(r.lightDone()).isEqualTo(1);
        assertThat(r.averageRating()).isEqualTo(4.0);
        assertThat(r.vitalsRecorded()).isEqualTo(1);
        assertThat(r.maxHeartRateBpm()).isEqualTo(230);
        assertThat(r.thresholdAlerts()).isEqualTo(1);
        assertThat(r.weightKg()).isEqualByComparingTo("500.0");
    }

    @Test
    void staffSeeAllDoneSessionsRegardlessOfEvaluation() {
        for (var u : java.util.List.of(trainer, vet, manager)) {
            WeeklyReportResponse r = service.report(horse.getId(), null, auth(u));
            assertThat(r.sessionsDone()).as(u.getRole().getCode().name()).isEqualTo(1);
            assertThat(r.distanceDoneM()).isEqualTo(1400);
            assertThat(r.vitalsRecorded()).isEqualTo(1);
            assertThat(r.thresholdAlerts()).isEqualTo(1);
            assertThat(r.weightKg()).isEqualByComparingTo("500.0");
        }
    }

    @Test
    void defaultWeekFollowsClock() {
        WeeklyReportResponse r = service.report(horse.getId(), null, auth(trainer));
        assertThat(r.weekStart()).isEqualTo(TrainingRules.weekStart(TODAY));
        assertThat(r.weekEnd()).isEqualTo(TrainingRules.weekStart(TODAY).plusDays(6));
    }
}
