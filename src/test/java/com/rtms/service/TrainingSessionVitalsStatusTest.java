package com.rtms.service;

import com.rtms.dto.request.CompleteSessionRequest;
import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Nhóm 2 và 5: gói chốt lúc hoàn thành, vitalsStatus/vitalsDeadline, số đo đủ 5 chỉ số, ghi chú hoàn thành. */
class TrainingSessionVitalsStatusTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired TrainingSessionPresenter presenter;
    @Autowired VitalSignService vitalService;
    @Autowired Validator validator;
    @Autowired Clock clock;

    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        horse.setServicePackage(ServicePackage.BASIC);
        plan = plan(horse, TrainingPhase.BUILD, TODAY.minusDays(5), TODAY.plusDays(30));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private TrainingSession done(SessionIntensity intensity, long hoursAgo) {
        TrainingSession s = session(plan, TODAY, LocalTime.of(6, 0), 1400, intensity, SessionStatus.DONE);
        s.setCompletedAt(now().minusHours(hoursAgo));
        s.setPackageAtCompletion(ServicePackage.BASIC);
        return sessions.save(s);
    }

    private TrainingSessionResponse view(TrainingSession s, com.rtms.entity.User u) {
        return presenter.one(s, auth(u));
    }

    @Test
    void notRequiredForBasicLightButVetCanStillRecord() {
        TrainingSession s = done(SessionIntensity.LIGHT, 2);
        TrainingSessionResponse r = view(s, trainer);
        assertThat(r.vitalsStatus()).isEqualTo(VitalsStatus.NOT_REQUIRED);
        assertThat(r.vitalsDeadline()).isNull();
        assertThat(vitalService.pending(auth(vet))).extracting(p -> p.sessionId()).doesNotContain(s.getId());

        vitalService.record(s.getId(), new RecordVitalSignsRequest(150, 40, new BigDecimal("38.0"), null, new BigDecimal("480.5")), auth(vet));
        TrainingSessionResponse after = view(s, trainer);
        assertThat(after.vitalsStatus()).isEqualTo(VitalsStatus.RECORDED);
        assertThat(after.respiratoryRate()).isEqualTo(40);
        assertThat(after.weightKg()).isEqualByComparingTo("480.5");
    }

    @Test
    void pendingThenOverdueWithDeadline() {
        TrainingSession s = done(SessionIntensity.HEAVY, 2);
        TrainingSessionResponse r = view(s, trainer);
        assertThat(r.vitalsStatus()).isEqualTo(VitalsStatus.PENDING);
        assertThat(r.vitalsDeadline()).isEqualTo(s.getCompletedAt().plusHours(24));
        assertThat(vitalService.pending(auth(vet))).extracting(p -> p.sessionId()).contains(s.getId());

        s.setCompletedAt(now().minusHours(25));
        assertThat(view(s, trainer).vitalsStatus()).isEqualTo(VitalsStatus.OVERDUE);
    }

    @Test
    void recordedTakesPriority() {
        TrainingSession s = done(SessionIntensity.MEDIUM, 3);
        vitalService.record(s.getId(), new RecordVitalSignsRequest(150, 40, new BigDecimal("38.0"), new BigDecimal("40"), new BigDecimal("480")), auth(vet));
        TrainingSessionResponse r = view(s, trainer);
        assertThat(r.vitalsStatus()).isEqualTo(VitalsStatus.RECORDED);
        assertThat(r.heartRateBpm()).isEqualTo(150);
        assertThat(r.respiratoryRate()).isEqualTo(40);
        assertThat(r.weightKg()).isEqualByComparingTo("480");
    }

    @Test
    void ownerSeesNothingBeforeEvaluation() {
        TrainingSession s = done(SessionIntensity.HEAVY, 3);
        vitalService.record(s.getId(), new RecordVitalSignsRequest(150, 40, new BigDecimal("38.0"), null, new BigDecimal("480")), auth(vet));
        TrainingSessionResponse r = view(s, owner);
        assertThat(r.vitalsStatus()).isNull();
        assertThat(r.vitalsDeadline()).isNull();
        assertThat(r.respiratoryRate()).isNull();
        assertThat(r.weightKg()).isNull();
        s.setEvaluatedAt(now());
        s.setRating(4);
        assertThat(view(s, owner).vitalsStatus()).isEqualTo(VitalsStatus.RECORDED);
    }

    @Test
    void packageChangeAfterCompletionKeepsStatus() {
        TrainingSession s = session(plan, TODAY, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        sessionService.complete(s.getId(), auth(trainer));
        assertThat(s.getPackageAtCompletion()).isEqualTo(ServicePackage.BASIC);
        horse.setServicePackage(ServicePackage.ADVANCED);
        horses.save(horse);
        assertThat(view(s, trainer).vitalsStatus()).isEqualTo(VitalsStatus.NOT_REQUIRED);
        assertThat(vitalService.pending(auth(vet))).extracting(p -> p.sessionId()).doesNotContain(s.getId());
    }

    @Test
    void legacySessionIsFixedOnceFromCurrentPackage() {
        TrainingSession s = session(plan, TODAY, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.DONE);
        s.setCompletedAt(now().minusHours(1));
        sessions.save(s);
        assertThat(s.getPackageAtCompletion()).isNull();
        assertThat(view(s, trainer).vitalsStatus()).isEqualTo(VitalsStatus.NOT_REQUIRED);
        assertThat(s.getPackageAtCompletion()).isEqualTo(ServicePackage.BASIC);
        horse.setServicePackage(ServicePackage.ADVANCED);
        assertThat(view(s, trainer).vitalsStatus()).isEqualTo(VitalsStatus.NOT_REQUIRED);
    }

    // ---- ghi chú hoàn thành ---------------------------------------------------------------------------

    private TrainingSession planned() {
        return session(plan, TODAY, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
    }

    @Test
    void completeWithNoteStoresAuthorFromLoggedInUser() {
        TrainingSession s = planned();
        s.setGroom(groom);
        TrainingSessionResponse r = sessionService.complete(s.getId(), auth(groom), "Ngựa chạy tốt");
        assertThat(r.completionNote()).isEqualTo("Ngựa chạy tốt");
        assertThat(r.completedByName()).isEqualTo(groom.getFullName());
        assertThat(r.completedAt()).isNotNull();
    }

    @Test
    void completeWithoutNoteStillWorks() {
        TrainingSessionResponse r = sessionService.complete(planned().getId(), auth(trainer));
        assertThat(r.status()).isEqualTo(SessionStatus.DONE);
        assertThat(r.completionNote()).isNull();
    }

    @Test
    void noteLongerThan1000IsRejectedByValidation() {
        assertThat(validator.validate(new CompleteSessionRequest("x".repeat(1001)))).isNotEmpty();
        assertThat(validator.validate(new CompleteSessionRequest("x".repeat(1000)))).isEmpty();
        assertThat(validator.validate(new CompleteSessionRequest(null))).isEmpty();
    }

    @Test
    void ownerNeverSeesNoteOrAuthor() {
        TrainingSession s = planned();
        sessionService.complete(s.getId(), auth(trainer), "Nội bộ");
        s.setEvaluatedAt(now());
        s.setRating(5);
        TrainingSessionResponse r = view(s, owner);
        assertThat(r.completionNote()).isNull();
        assertThat(r.completedByName()).isNull();
        assertThat(view(s, trainer).completionNote()).isEqualTo("Nội bộ");
    }
}
