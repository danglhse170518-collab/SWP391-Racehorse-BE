package com.rtms.service;

import com.rtms.entity.MedicalRecord;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.VitalSign;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Flow 02 – cân nặng hiện tại và xu hướng cân nặng của ngựa (change training-weight-display). */
class HorseWeightServiceTest extends TrainingTestBase {

    @Autowired HorseWeightService weightService;

    private TrainingSession session;

    @BeforeEach
    void session() {
        TrainingPlan plan = plan(horse, TrainingPhase.BASE, LocalDate.now().minusDays(10), LocalDate.now().plusDays(20));
        session = session(plan, LocalDate.now(), null, 1600, SessionIntensity.LIGHT, SessionStatus.DONE);
    }

    private MedicalRecord exam(String weight, LocalDateTime at) {
        return medicalRecords.save(MedicalRecord.builder().horse(horse).vet(vet).examType(ExamType.INCIDENT)
                .examDate(at).severity(Severity.MODERATE).weightKg(new BigDecimal(weight)).build());
    }

    private VitalSign vital(String weight) {
        return vitalSigns.save(VitalSign.builder().session(session).recordedBy(vet).heartRateBpm(150)
                .temperatureC(new BigDecimal("37.8")).weightKg(new BigDecimal(weight)).build());
    }

    @Test
    void latestReadingWinsAcrossExamAndVitalSign() {
        exam("450.0", LocalDateTime.now().minusDays(10));
        vital("447.5");

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.current().weightKg()).isEqualByComparingTo("447.5");
        assertThat(s.current().source()).isEqualTo(HorseWeightService.Source.VITAL_SIGN);
        assertThat(s.current().date()).isEqualTo(LocalDate.now());
    }

    @Test
    void sameDayVitalSignCountsAsNewerThanTheExam() {
        exam("450.0", LocalDateTime.now());
        vital("447.5");

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.current().source()).isEqualTo(HorseWeightService.Source.VITAL_SIGN);
        assertThat(s.history()).extracting(r -> r.source())
                .containsExactly(HorseWeightService.Source.VITAL_SIGN, HorseWeightService.Source.MEDICAL_EXAM);
    }

    @Test
    void fallsBackToTheAdmissionWeightWhenThereAreNoReadings() {
        horse.setWeightKg(new BigDecimal("440.0"));
        horse.setAdmittedAt(LocalDate.now().minusMonths(2));
        horses.save(horse);

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.current().weightKg()).isEqualByComparingTo("440.0");
        assertThat(s.current().source()).isEqualTo(HorseWeightService.Source.ADMISSION);
        assertThat(s.changeKg()).isNull();
        assertThat(s.changePct()).isNull();
    }

    @Test
    void admissionWeightWithUnknownDateDoesNotBreakTheSummary() {
        horse.setWeightKg(new BigDecimal("440.0"));
        horse.setAdmittedAt(null);
        horses.save(horse);

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.current().weightKg()).isEqualByComparingTo("440.0");
        assertThat(s.current().date()).isNull();
    }

    @Test
    void noWeightAnywhereGivesAnEmptySummary() {
        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.current()).isNull();
        assertThat(s.history()).isEmpty();
        assertThat(s.changeKg()).isNull();
    }

    @Test
    void changeIsComputedBetweenTheTwoNewestReadings() {
        exam("450.0", LocalDateTime.now().minusDays(20));
        exam("441.0", LocalDateTime.now().minusDays(5));

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.history()).extracting(r -> r.weightKg().toPlainString()).containsExactly("441.0", "450.0");
        assertThat(s.changeKg()).isEqualByComparingTo("-9.0");
        assertThat(s.changePct()).isEqualByComparingTo("-2.0");
    }

    @Test
    void singleReadingHasNoChange() {
        exam("450.0", LocalDateTime.now().minusDays(3));

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.history()).hasSize(1);
        assertThat(s.changeKg()).isNull();
        assertThat(s.changePct()).isNull();
    }

    @Test
    void historyIsLimitedToFiveReadingsNewestFirst() {
        for (int i = 1; i <= 7; i++) exam(String.valueOf(430 + i), LocalDateTime.now().minusDays(30 - i));

        HorseWeightService.Summary s = weightService.summary(horse);

        assertThat(s.history()).hasSize(5);
        assertThat(s.current().weightKg()).isEqualByComparingTo("437");
    }
}
