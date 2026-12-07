package com.rtms.service;

import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.TrainingPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Flow 02 – BR-62: đề xuất hạ giai đoạn khi điểm thấp hoặc nhiều cảnh báo; chỉ thông báo, không sửa giáo án. */
class LoadAdjustmentTest extends TrainingTestBase {

    @Autowired LoadAdjustmentService loadAdjustment;
    @Autowired VitalSignService vitalService;

    private final LocalDate today = LocalDate.now();
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(10), today.plusDays(30));
    }

    private TrainingSession rated(int rating, long evaluatedHoursAgo) {
        TrainingSession s = session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.LIGHT, SessionStatus.DONE);
        s.setRating(rating);
        s.setEvaluatedAt(hoursAgo(evaluatedHoursAgo));
        return sessions.save(s);
    }

    private TrainingSession doneRecently() {
        TrainingSession s = session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.HEAVY, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(1));
        return sessions.save(s);
    }

    private long suggestions() {
        return titlesOf(trainer).stream().filter(t -> t.startsWith("Đề xuất hạ giai đoạn")).count();
    }

    @Test
    void lowAverageOfLastThreeRatingsSuggestsLowerPhase() {
        rated(2, 30);
        rated(3, 20);
        rated(2, 10);
        assertThat(loadAdjustment.evaluate(horse)).isEqualTo(1);
        assertThat(suggestions()).isEqualTo(1);
    }

    @Test
    void averageAboveThresholdSendsNothing() {
        rated(3, 30);
        rated(3, 20);
        rated(4, 10);
        assertThat(loadAdjustment.evaluate(horse)).isZero();
        assertThat(suggestions()).isZero();
    }

    @Test
    void fewerThanThreeRatingsSendsNothing() {
        rated(1, 20);
        rated(1, 10);
        assertThat(loadAdjustment.evaluate(horse)).isZero();
    }

    @Test
    void onlyTheLastThreeRatingsCount() {
        rated(1, 50);
        rated(4, 30);
        rated(4, 20);
        rated(5, 10);
        assertThat(loadAdjustment.evaluate(horse)).isZero();
    }

    @Test
    void secondCallDoesNotRepeatTheSuggestion() {
        rated(2, 30);
        rated(2, 20);
        rated(2, 10);
        assertThat(loadAdjustment.evaluate(horse)).isEqualTo(1);
        assertThat(loadAdjustment.evaluate(horse)).isZero();
        assertThat(suggestions()).isEqualTo(1);
    }

    @Test
    void twoAlertsInSevenDaysSuggestLowerPhase() {
        RecordVitalSignsRequest hot = new RecordVitalSignsRequest(230, 40, new BigDecimal("38.0"), null, null);
        vitalService.record(doneRecently().getId(), hot, auth(vet));
        assertThat(suggestions()).isZero();
        vitalService.record(doneRecently().getId(), hot, auth(vet));
        assertThat(suggestions()).isEqualTo(1);
    }

    @Test
    void horseWithoutTrainerIsSkipped() {
        rated(1, 30);
        rated(1, 20);
        rated(1, 10);
        horse.setTrainer(null);
        assertThat(loadAdjustment.evaluate(horse)).isZero();
    }
}
