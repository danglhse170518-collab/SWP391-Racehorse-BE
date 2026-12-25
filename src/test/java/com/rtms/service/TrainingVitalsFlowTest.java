package com.rtms.service;

import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.dto.response.VitalSignResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Flow 02 – chỉ số sinh tồn sau buổi tập, bộ kiểm tra ngưỡng, xem và xử lý cảnh báo. */
class TrainingVitalsFlowTest extends TrainingTestBase {
    /** Theo đồng hồ cố định của test (vitalsStatus và hạn 24h dùng clock), không theo giờ thật. */
    protected static java.time.LocalDateTime hoursAgo(long hours) {
        return TODAY.atTime(10, 0).minusHours(hours);
    }


    @Autowired java.time.Clock clock;
    @Autowired VitalSignService vitalService;
    @Autowired ThresholdAlertService alertService;
    @Autowired NotificationService notificationService;
    @Autowired LoadAdjustmentService loadAdjustment;
    @Autowired TrainingSessionService sessionService;

    private final LocalDate today = LocalDate.now();
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30));
    }

    private TrainingSession done(SessionIntensity intensity, long completedHoursAgo) {
        TrainingSession s = session(plan, today, LocalTime.of(6, 0), 1400, intensity, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(completedHoursAgo));
        return sessions.save(s);
    }

    private RecordVitalSignsRequest vitals(int hr, String temp) {
        return new RecordVitalSignsRequest(hr, 40, new BigDecimal(temp), new BigDecimal("55.5"), new BigDecimal("512.3"));
    }

    private void assertRejected(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run).satisfies(e -> assertThat(statusOf(e)).isEqualTo(status)).hasMessageContaining(message);
    }

    // ---- nhập chỉ số ---------------------------------------------------------------------------------

    @Test
    void vetRecordsVitalsOfADoneHeavySession() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse r = vitalService.record(s.getId(), vitals(160, "38.0"), auth(vet));

        assertThat(r.sessionId()).isEqualTo(s.getId());
        assertThat(r.horseId()).isEqualTo(horse.getId());
        assertThat(r.recordedById()).isEqualTo(vet.getId());
        assertThat(r.heartRateBpm()).isEqualTo(160);
        assertThat(r.respiratoryRate()).isEqualTo(40);
        assertThat(r.temperatureC()).isEqualByComparingTo("38.0");
        assertThat(r.speedKmh()).isEqualByComparingTo("55.5");
        assertThat(r.alerts()).isEmpty();
        assertThat(vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(s.getId())).hasSize(1);
    }

    @Test
    void respiratoryRateSpeedAndWeightAreOptional() {
        TrainingSession s = done(SessionIntensity.MEDIUM, 2);
        VitalSignResponse r = vitalService.record(s.getId(), new RecordVitalSignsRequest(150, null, new BigDecimal("37.8"), null, null),
                auth(vet));
        assertThat(r.respiratoryRate()).isNull();
        assertThat(r.speedKmh()).isNull();
        assertThat(r.weightKg()).isNull();
    }

    @Test
    void heartRateOutsideTwentyToTwoFiftyIsRejected() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertRejected(() -> vitalService.record(s.getId(), vitals(15, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp tim");
        assertRejected(() -> vitalService.record(s.getId(), vitals(19, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp tim");
        assertRejected(() -> vitalService.record(s.getId(), vitals(251, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp tim");
        assertRejected(() -> vitalService.record(s.getId(), vitals(260, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp tim");
        assertThat(vitalService.record(s.getId(), vitals(20, "38.0"), auth(vet)).heartRateBpm()).isEqualTo(20);
        // Mỗi buổi chỉ nhập sinh hiệu một lần nên giá trị biên còn lại nhập trên buổi khác.
        TrainingSession other = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(other.getId(), vitals(250, "38.0"), auth(vet)).heartRateBpm()).isEqualTo(250);
    }

    @Test
    void temperatureOutsideThirtyFiveToFortyTwoIsRejected() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertRejected(() -> vitalService.record(s.getId(), vitals(160, "34.9"), auth(vet)), HttpStatus.BAD_REQUEST, "Thân nhiệt");
        assertRejected(() -> vitalService.record(s.getId(), vitals(160, "34.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Thân nhiệt");
        assertRejected(() -> vitalService.record(s.getId(), vitals(160, "42.1"), auth(vet)), HttpStatus.BAD_REQUEST, "Thân nhiệt");
        assertRejected(() -> vitalService.record(s.getId(), vitals(160, "43.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Thân nhiệt");
        assertThat(vitalService.record(s.getId(), vitals(160, "35.0"), auth(vet)).temperatureC()).isEqualByComparingTo("35.0");
        TrainingSession other = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(other.getId(), vitals(160, "42.0"), auth(vet)).temperatureC()).isEqualByComparingTo("42.0");
    }

    @Test
    void respiratoryRateOutsideFourToOneFiftyIsRejected() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, 3, new BigDecimal("38"), null, null),
                auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp thở");
        assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, 151, new BigDecimal("38"), null, null),
                auth(vet)), HttpStatus.BAD_REQUEST, "Nhịp thở");
        assertThat(vitalService.record(s.getId(), new RecordVitalSignsRequest(160, 4, new BigDecimal("38"), null, null), auth(vet))
                .respiratoryRate()).isEqualTo(4);
    }

    @Test
    void speedAndWeightMustBePositive() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                BigDecimal.ZERO, null), auth(vet)), HttpStatus.BAD_REQUEST, "Tốc độ");
        assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                null, new BigDecimal("-1")), auth(vet)), HttpStatus.BAD_REQUEST, "Cân nặng");
    }

    @Test
    void onlyDoneSessionsAcceptVitals() {
        TrainingSession planned = session(plan, today.plusDays(1), null, 1400, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        assertRejected(() -> vitalService.record(planned.getId(), vitals(160, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "tập xong");
        TrainingSession missed = session(plan, today.minusDays(1), null, 1400, SessionIntensity.HEAVY, SessionStatus.MISSED);
        assertRejected(() -> vitalService.record(missed.getId(), vitals(160, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "tập xong");
        assertRejected(() -> vitalService.record(99999L, vitals(160, "38.0"), auth(vet)), HttpStatus.NOT_FOUND, "buổi tập");
    }

    @Test
    void onlyAVeterinarianMayRecord() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        for (var u : new com.rtms.entity.User[]{groom, trainer, manager, owner}) {
            assertRejected(() -> vitalService.record(s.getId(), vitals(160, "38.0"), auth(u)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        }
    }

    @Test
    void windowOfTwentyFourHoursAppliesToMediumAndHeavyOnly() {
        TrainingSession lateHeavy = done(SessionIntensity.HEAVY, 25);
        assertRejected(() -> vitalService.record(lateHeavy.getId(), vitals(160, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "Club Manager");
        TrainingSession lateMedium = done(SessionIntensity.MEDIUM, 25);
        assertRejected(() -> vitalService.record(lateMedium.getId(), vitals(160, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "quá 24 giờ");

        TrainingSession inTime = done(SessionIntensity.MEDIUM, 23);
        assertThat(vitalService.record(inTime.getId(), vitals(160, "38.0"), auth(vet)).id()).isNotNull();
        // Gói cơ bản: buổi Nhẹ nhập lúc nào cũng được. Gói nâng cao: mọi buổi đều phải nhập trong 24 giờ.
        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.BASIC);
        TrainingSession lightAnyTime = done(SessionIntensity.LIGHT, 100);
        assertThat(vitalService.record(lightAnyTime.getId(), vitals(120, "37.5"), auth(vet)).id()).isNotNull();
        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.ADVANCED);
        TrainingSession lateLightAdvanced = done(SessionIntensity.LIGHT, 30);
        assertRejected(() -> vitalService.record(lateLightAdvanced.getId(), vitals(120, "37.5"), auth(vet)), HttpStatus.BAD_REQUEST, "quá 24 giờ");
    }

    // ---- ngưỡng và cảnh báo --------------------------------------------------------------------------

    @Test
    void heartRateAboveTheThresholdRaisesOneAlertAndNotifiesTrainerAndVet() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse r = vitalService.record(s.getId(), vitals(230, "38.0"), auth(vet));

        assertThat(r.alerts()).singleElement().satisfies(a -> {
            assertThat(a.metric()).isEqualTo(AlertMetric.HEART_RATE);
            assertThat(a.value()).isEqualByComparingTo("230");
            assertThat(a.threshold()).isEqualByComparingTo("220");
            assertThat(a.handled()).isFalse();
        });
        assertThat(titlesOf(trainer)).contains("Cảnh báo chỉ số vượt ngưỡng");
        assertThat(titlesOf(vet)).contains("Cảnh báo chỉ số vượt ngưỡng");
        assertThat(titlesOf(trainer)).doesNotContain("Kết quả sinh hiệu sau tập");
        assertThat(alerts.countByHorse_IdAndHandledAtIsNull(horse.getId())).isEqualTo(1);
    }

    @Test
    void bothHeartRateAndTemperatureAboveTheLimitRaiseTwoAlerts() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse r = vitalService.record(s.getId(), vitals(230, "39.0"), auth(vet));
        assertThat(r.alerts()).extracting(ThresholdAlertResponse::metric)
                .containsExactlyInAnyOrder(AlertMetric.HEART_RATE, AlertMetric.TEMPERATURE);
    }

    @Test
    void valuesExactlyAtTheLimitRaiseNoAlert() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(s.getId(), vitals(220, "38.5"), auth(vet)).alerts()).isEmpty();
        assertThat(alerts.count()).isZero();
        assertThat(titlesOf(trainer)).containsOnlyOnce("Kết quả sinh hiệu sau tập");
        assertThat(titlesOf(otherTrainer)).doesNotContain("Kết quả sinh hiệu sau tập");
    }

    @Test
    void temperatureIsJudgedAfterRoundingToOneDecimal() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(s.getId(), vitals(160, "38.54"), auth(vet)).alerts()).isEmpty();
        TrainingSession other = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(other.getId(), vitals(160, "38.6"), auth(vet)).alerts()).hasSize(1);
    }

    @Test
    void aChangedSettingMovesTheThreshold() {
        TrainingSettings custom = mock(TrainingSettings.class);
        when(custom.maxHeartRateBpm()).thenReturn(200);
        when(custom.maxTemperatureC()).thenReturn(new BigDecimal("38.5"));
        VitalSignService strict = new VitalSignService(sessions, vitalSigns, alerts, custom, notificationService, users, loadAdjustment, new TrainingNotifier(notificationService, notifications), clock);

        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse r = strict.record(s.getId(), vitals(210, "38.0"), auth(vet));
        assertThat(r.alerts()).singleElement().satisfies(a -> assertThat(a.threshold()).isEqualByComparingTo("200"));
    }

    @Test
    void horseWithoutAVetStillRaisesTheAlertForTheTrainer() {
        horse.setVet(null);
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        assertThat(vitalService.record(s.getId(), vitals(240, "38.0"), auth(vet)).alerts()).hasSize(1);
        assertThat(titlesOf(trainer)).contains("Cảnh báo chỉ số vượt ngưỡng");
    }

    // ---- xem và xử lý cảnh báo -----------------------------------------------------------------------

    private ThresholdAlertResponse raise(Horse h, String hr) {
        TrainingPlan p = h.getId().equals(horse.getId()) ? plan : plan(h, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30));
        TrainingSession s = session(p, today, LocalTime.of(6, 0), 1400, SessionIntensity.HEAVY, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(2));
        sessions.save(s);
        return vitalService.record(s.getId(), vitals(Integer.parseInt(hr), "38.0"), auth(vet)).alerts().get(0);
    }

    @Test
    void alertListHasOpenOnesFirstThenNewest() {
        ThresholdAlertResponse first = raise(horse, "230");
        ThresholdAlertResponse second = raise(horse, "235");
        ThresholdAlertResponse third = raise(horse, "240");
        alertService.handle(second.id(), auth(vet));

        var page = alertService.list(null, null, 0, 20, auth(vet));
        assertThat(page.items()).extracting(ThresholdAlertResponse::id).containsExactly(third.id(), first.id(), second.id());
    }

    @Test
    void alertListFiltersByHorseAndHandledState() {
        Horse other = horse("HF2040", "Gió Lốc", 5, HealthStatus.ELIGIBLE);
        ThresholdAlertResponse mine = raise(horse, "230");
        raise(other, "231");
        alertService.handle(mine.id(), auth(vet));

        assertThat(alertService.list(horse.getId(), null, 0, 20, auth(vet)).totalItems()).isEqualTo(1);
        assertThat(alertService.list(null, true, 0, 20, auth(vet)).items()).extracting(ThresholdAlertResponse::id).containsExactly(mine.id());
        assertThat(alertService.list(null, false, 0, 20, auth(vet)).items()).singleElement()
                .satisfies(a -> assertThat(a.horseId()).isEqualTo(other.getId()));
    }

    @Test
    void alertListIsPaginated() {
        for (int i = 0; i < 3; i++) raise(horse, String.valueOf(230 + i));
        var page = alertService.list(null, null, 0, 2, auth(vet));
        assertThat(page.items()).hasSize(2);
        assertThat(page.totalItems()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    void onlyTheVetHandlesAnAlertAndTheHandlerIsRecorded() {
        ThresholdAlertResponse a = raise(horse, "230");
        ThresholdAlertResponse handled = alertService.handle(a.id(), auth(vet));
        assertThat(handled.handled()).isTrue();
        assertThat(handled.handledById()).isEqualTo(vet.getId());
        assertThat(handled.handledAt()).isNotNull();

        ThresholdAlertResponse b = raise(horse, "231");
        assertThat(alertService.handle(b.id(), auth(vet)).handledById()).isEqualTo(vet.getId());
    }

    @Test
    void anAlertCanBeHandledOnlyOnce() {
        ThresholdAlertResponse a = raise(horse, "230");
        alertService.handle(a.id(), auth(vet));
        assertRejected(() -> alertService.handle(a.id(), auth(vet)), HttpStatus.CONFLICT, "đã được xử lý");
    }

    @Test
    void otherRolesCannotHandleAndAnotherTrainerIsRejected() {
        ThresholdAlertResponse a = raise(horse, "230");
        assertRejected(() -> alertService.handle(a.id(), auth(trainer)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        assertRejected(() -> alertService.handle(a.id(), auth(otherTrainer)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        assertRejected(() -> alertService.handle(a.id(), auth(manager)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        assertRejected(() -> alertService.handle(a.id(), auth(groom)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        assertRejected(() -> alertService.handle(99999L, auth(vet)), HttpStatus.NOT_FOUND, "cảnh báo");
    }

    // ---- flow2-backend-fixes: nhập một lần và cận trên (F2-06, F2-07) -----------------------------------------

    private static com.rtms.exception.ApiException api(Throwable e) {
        return (com.rtms.exception.ApiException) e;
    }

    @Test
    void secondSubmissionIs409AndKeepsTheStoredValuesAndAlerts() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse first = vitalService.record(s.getId(), vitals(230, "38.0"), auth(vet));
        assertThat(first.alerts()).hasSize(1);
        long alertsBefore = alerts.count();

        assertThatThrownBy(() -> vitalService.record(s.getId(), vitals(240, "39.5"), auth(vet))).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(api(e).getCode()).isEqualTo("VITALS_ALREADY_RECORDED");
        });
        var stored = vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(s.getId());
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getHeartRateBpm()).isEqualTo(230);
        assertThat(alerts.count()).isEqualTo(alertsBefore);
        assertThat(titlesOf(trainer).stream().filter("Cảnh báo chỉ số vượt ngưỡng"::equals)).hasSize(1);
    }

    @Test
    void secondSubmissionIsRefusedEvenWhenTheFirstOneIsOlderThanTheWindow() {
        // Thứ tự kiểm tra: vai trò, DONE, đã có sinh hiệu, rồi mới tới hạn 24 giờ.
        TrainingSession s = done(SessionIntensity.HEAVY, 30);
        vitalSigns.save(com.rtms.entity.VitalSign.builder().session(s).recordedBy(vet).heartRateBpm(150)
                .temperatureC(new BigDecimal("38.0")).recordedAt(hoursAgo(29)).build());
        assertThatThrownBy(() -> vitalService.record(s.getId(), vitals(150, "38.0"), auth(vet)))
                .satisfies(e -> assertThat(api(e).getCode()).isEqualTo("VITALS_ALREADY_RECORDED"));
    }

    @Test
    void roleAndDoneChecksComeBeforeTheAlreadyRecordedCheck() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        vitalService.record(s.getId(), vitals(150, "38.0"), auth(vet));
        assertRejected(() -> vitalService.record(s.getId(), vitals(150, "38.0"), auth(trainer)), HttpStatus.FORBIDDEN, "bác sĩ thú y");
        TrainingSession planned = session(plan, today.plusDays(1), null, 1400, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        assertRejected(() -> vitalService.record(planned.getId(), vitals(150, "38.0"), auth(vet)), HttpStatus.BAD_REQUEST, "tập xong");
    }

    @Test
    void vitalsRecordedAtIsSetAfterTheFirstSubmission() {
        TrainingSession s = done(SessionIntensity.MEDIUM, 2);
        assertThat(sessionService.get(s.getId(), auth(trainer)).vitalsRecordedAt()).isNull();
        vitalService.record(s.getId(), vitals(150, "38.0"), auth(vet));
        assertThat(sessionService.get(s.getId(), auth(trainer)).vitalsRecordedAt()).isNotNull();
    }

    @Test
    void speedRangeIsZeroExclusiveToNinety() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        for (String bad : new String[]{"95", "90.1", "-5", "0"}) {
            assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                    new BigDecimal(bad), null), auth(vet)), HttpStatus.BAD_REQUEST, "Tốc độ");
        }
        assertThat(vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(s.getId())).isEmpty();
        assertThat(vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                new BigDecimal("90"), null), auth(vet)).speedKmh()).isEqualByComparingTo("90");
    }

    @Test
    void weightRangeIsZeroExclusiveToFifteenHundred() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        for (String bad : new String[]{"1501", "-5", "0"}) {
            assertRejected(() -> vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                    null, new BigDecimal(bad)), auth(vet)), HttpStatus.BAD_REQUEST, "Cân nặng");
        }
        assertThat(vitalSigns.findBySession_IdOrderByRecordedAtDescIdDesc(s.getId())).isEmpty();
        assertThat(vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"),
                null, new BigDecimal("1500")), auth(vet)).weightKg()).isEqualByComparingTo("1500");
    }

    @Test
    void omittedOptionalValuesAreSaved() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        VitalSignResponse r = vitalService.record(s.getId(), new RecordVitalSignsRequest(160, null, new BigDecimal("38"), null, null), auth(vet));
        assertThat(r.id()).isNotNull();
        assertThat(r.speedKmh()).isNull();
        assertThat(r.weightKg()).isNull();
        assertThat(r.respiratoryRate()).isNull();
    }
}
