package com.rtms.service;

import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.PendingVitalSessionResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 02 – phản hồi review: báo bác sĩ nhập chỉ số, danh sách chờ nhập, và kiểm tra định dạng link video. */
class TrainingVitalsPendingTest extends TrainingTestBase {
    /** Theo đồng hồ cố định của test (vitalsStatus và hạn 24h dùng clock), không theo giờ thật. */
    protected static java.time.LocalDateTime hoursAgo(long hours) {
        return TODAY.atTime(10, 0).minusHours(hours);
    }


    @Autowired TrainingSessionService sessionService;
    @Autowired VitalSignService vitalService;
    @Autowired Validator validator;

    private final LocalDate today = TODAY;
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        // Quy tắc buổi Vừa/Nặng mới cần chỉ số là của gói cơ bản; gói nâng cao kiểm tra riêng bên dưới.
        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.BASIC);
        plan = plan(horse, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30));
    }

    @Test
    void advancedPackageNeedsVitalsAfterLightSessionsToo() {
        horse.setServicePackage(com.rtms.entity.enums.ServicePackage.ADVANCED);
        TrainingSession light = session(plan, today, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        sessionService.complete(light.getId(), auth(trainer));
        assertThat(notifications.findAll()).anySatisfy(n -> assertThat(n.getTitle()).startsWith("Cần nhập chỉ số sinh tồn"));
        assertThat(vitalService.pending(auth(vet))).extracting(p -> p.sessionId()).contains(light.getId());
    }

    private TrainingSession done(TrainingPlan p, SessionIntensity intensity, long completedHoursAgo) {
        TrainingSession s = session(p, today, LocalTime.of(6, 0), 1400, intensity, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(completedHoursAgo));
        return sessions.save(s);
    }

    private static final String NOTIFY_TITLE = "Cần nhập chỉ số sinh tồn cho Sấm Chớp";

    // ---- thông báo cho bác sĩ -------------------------------------------------------------------------

    @Test
    void completingAHeavyOrMediumSessionNotifiesTheHorsesVet() {
        TrainingSession heavy = session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.HEAVY, SessionStatus.IN_PROGRESS);
        sessionService.complete(heavy.getId(), auth(trainer));

        assertThat(titlesOf(vet)).contains(NOTIFY_TITLE);
    }

    @Test
    void completingALightSessionDoesNotNotifyTheVet() {
        TrainingSession light = session(plan, today, LocalTime.of(6, 0), 1200, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        sessionService.complete(light.getId(), auth(trainer));

        assertThat(titlesOf(vet)).doesNotContain(NOTIFY_TITLE);
    }

    @Test
    void completingASessionOfAHorseWithoutVetStillWorks() {
        horse.setVet(null);
        horses.save(horse);
        TrainingSession medium = session(plan, today, LocalTime.of(6, 0), 1400, SessionIntensity.MEDIUM, SessionStatus.IN_PROGRESS);

        assertThat(sessionService.complete(medium.getId(), auth(trainer)).status()).isEqualTo(SessionStatus.DONE);
        assertThat(titlesOf(vet)).doesNotContain(NOTIFY_TITLE);
    }

    // ---- danh sách chờ nhập chỉ số -------------------------------------------------------------------

    @Test
    void pendingListHasOnlyDemandingSessionsWithinTheWindowAndNoVitalsYet() {
        TrainingSession waiting = done(plan, SessionIntensity.HEAVY, 3);
        TrainingSession older = done(plan, SessionIntensity.MEDIUM, 20);
        done(plan, SessionIntensity.HEAVY, 25);   // quá 24 giờ
        done(plan, SessionIntensity.LIGHT, 2);    // buổi Nhẹ không bắt buộc
        TrainingSession recorded = done(plan, SessionIntensity.HEAVY, 4);
        vitalService.record(recorded.getId(), new RecordVitalSignsRequest(150, 40, new BigDecimal("38.0"), null, null), auth(vet));

        List<PendingVitalSessionResponse> list = vitalService.pending(auth(vet));

        assertThat(list).extracting(PendingVitalSessionResponse::sessionId).containsExactly(older.getId(), waiting.getId());
        PendingVitalSessionResponse first = list.get(0);
        assertThat(first.horseName()).isEqualTo("Sấm Chớp");
        assertThat(first.deadline()).isEqualTo(older.getCompletedAt().plusHours(24));
    }

    @Test
    void pendingListSkipsHorsesOfAnotherVetButIncludesHorsesWithoutVet() {
        User otherVet = user("vet2@flow2.test", RoleCode.VETERINARIAN);
        Horse theirs = horse("HF2002", "Gió Núi", 5, HealthStatus.ELIGIBLE);
        theirs.setVet(otherVet);
        horses.save(theirs);
        Horse nobodys = horse("HF2003", "Mây Trắng", 5, HealthStatus.ELIGIBLE);
        nobodys.setVet(null);
        horses.save(nobodys);

        TrainingSession mine = done(plan, SessionIntensity.HEAVY, 2);
        done(plan(theirs, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30)), SessionIntensity.HEAVY, 2);
        TrainingSession unassigned = done(plan(nobodys, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30)),
                SessionIntensity.HEAVY, 2);

        assertThat(vitalService.pending(auth(vet))).extracting(PendingVitalSessionResponse::sessionId)
                .containsExactlyInAnyOrder(mine.getId(), unassigned.getId());
    }

    @Test
    void onlyAVetCanSeeThePendingList() {
        assertThatThrownBy(() -> vitalService.pending(auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));
    }

    // ---- nhắc lần hai ---------------------------------------------------------------------------------

    private long reminders() {
        return titlesOf(vet).stream().filter(t -> t.startsWith("Sắp hết hạn nhập chỉ số")).count();
    }

    @Test
    void secondReminderGoesOutOnceWhenLessThanFourHoursRemain() {
        done(plan, SessionIntensity.HEAVY, 21);   // còn 3 giờ
        done(plan, SessionIntensity.HEAVY, 10);   // còn lâu
        done(plan, SessionIntensity.HEAVY, 25);   // đã quá hạn
        done(plan, SessionIntensity.LIGHT, 21);   // buổi Nhẹ

        assertThat(vitalService.remindExpiringVitals(hoursAgo(0))).isEqualTo(1);
        assertThat(vitalService.remindExpiringVitals(hoursAgo(0))).isZero();
        assertThat(reminders()).isEqualTo(1);
    }

    @Test
    void noReminderOnceVitalsAreRecordedOrWhenHorseHasNoVet() {
        TrainingSession recorded = done(plan, SessionIntensity.HEAVY, 21);
        vitalService.record(recorded.getId(), new RecordVitalSignsRequest(150, 40, new BigDecimal("38.0"), null, null), auth(vet));
        Horse nobodys = horse("HF2004", "Mây Đen", 5, HealthStatus.ELIGIBLE);
        nobodys.setVet(null);
        horses.save(nobodys);
        done(plan(nobodys, TrainingPhase.BUILD, today.minusDays(5), today.plusDays(30)), SessionIntensity.HEAVY, 21);

        assertThat(vitalService.remindExpiringVitals(hoursAgo(0))).isZero();
        assertThat(reminders()).isZero();
    }

    // ---- định dạng link video ------------------------------------------------------------------------

    @Test
    void evaluationRejectsVideoLinksThatAreNotHttp() {
        for (String bad : List.of("javascript:alert(1)", "ftp://v.test/1", "data:text/html,x", "//v.test/1", "v.test/1", "http://")) {
            TrainingSession s = done(plan, SessionIntensity.MEDIUM, 1);
            assertThatThrownBy(() -> sessionService.evaluate(s.getId(), new EvaluateSessionRequest(4, null, List.of(bad)), auth(trainer)))
                    .as(bad).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
                    .hasMessageContaining("http://");
            assertThat(sessions.findById(s.getId()).orElseThrow().getVideos()).isEmpty();
        }
    }

    @Test
    void evaluationAcceptsHttpAndHttpsLinksCaseInsensitively() {
        TrainingSession s = done(plan, SessionIntensity.MEDIUM, 1);
        var r = sessionService.evaluate(s.getId(),
                new EvaluateSessionRequest(4, null, List.of("HTTPS://v.test/a", "http://v.test/b?x=1")), auth(trainer));
        assertThat(r.videoUrls()).containsExactly("HTTPS://v.test/a", "http://v.test/b?x=1");
    }

    @Test
    void requestValidationAlsoRejectsNonHttpLinksBeforeTheService() {
        var bad = new EvaluateSessionRequest(4, null, List.of("javascript:alert(1)"));
        var good = new EvaluateSessionRequest(4, null, List.of("https://v.test/1"));

        assertThat(validator.validate(bad)).extracting(v -> v.getMessage()).contains("Link video phải bắt đầu bằng http:// hoặc https://.");
        assertThat(validator.validate(good)).isEmpty();
    }
}
