package com.rtms.service;

import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 02 – buổi tập: xếp lịch với các giới hạn, dời, huỷ, giao Groom, bảng lịch, hoàn thành, đánh giá. */
class TrainingSessionFlowTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired EmergencyTrainingLockService emergencyLocks;
    @Autowired HorseTreatmentService treatment;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;

    private final LocalDate today = TODAY;
    private final LocalDate monday = MONDAY;
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, today, today.plusDays(60));
    }

    /** Ca còn trống của ngựa trong ngày: sáng trước, rồi chiều; đủ cả hai thì trả sáng (để test chạm giới hạn ngày). */
    private ShiftType freeShift(LocalDate date) {
        var taken = sessions.findAll().stream()
                .filter(s -> s.getPlan().getHorse().getId().equals(horse.getId()) && s.getSessionDate().equals(date))
                .filter(s -> TrainingShiftService.OCCUPYING.contains(s.getStatus()))
                .map(TrainingShiftService::shiftOf).toList();
        if (!taken.contains(ShiftType.MORNING)) return ShiftType.MORNING;
        return taken.contains(ShiftType.AFTERNOON) ? ShiftType.MORNING : ShiftType.AFTERNOON;
    }

    private SaveTrainingSessionRequest req(LocalDate date, int distance, SessionIntensity intensity) {
        return new SaveTrainingSessionRequest(date, freeShift(date), distance, null, Surface.TURF, intensity, null);
    }

    /** {@code time} chỉ để chọn ca: trước 13:00 là sáng, từ 13:00 là chiều (giờ thật của buổi là giờ của ca). */
    private SaveTrainingSessionRequest req(LocalDate date, String time, int distance, SessionIntensity intensity, Long groomId) {
        ShiftType shift = time == null ? freeShift(date) : ShiftType.of(LocalTime.parse(time));
        return new SaveTrainingSessionRequest(date, shift, distance, "3 vòng", Surface.DIRT, intensity, groomId);
    }

    /** Buổi của hôm nay (tạo thẳng, vì dịch vụ chỉ cho đặt từ ngày mai), tuỳ chọn có Groom được giao. */
    private TrainingSession todays(User assigned, SessionIntensity intensity) {
        TrainingSession s = session(plan, today, LocalTime.of(8, 0), 1200, intensity, SessionStatus.PLANNED);
        s.setShift(ShiftType.MORNING);
        s.setGroom(assigned);
        return sessions.save(s);
    }

    private TrainingSessionResponse add(LocalDate date, int distance, SessionIntensity intensity) {
        return sessionService.create(plan.getId(), req(date, distance, intensity), auth(trainer));
    }

    private void assertRejected(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run).satisfies(e -> assertThat(statusOf(e)).isEqualTo(status)).hasMessageContaining(message);
    }

    // ---- tạo buổi tập --------------------------------------------------------------------------------

    @Test
    void validSessionIsSavedAsPlannedWithEveryField() {
        TrainingSessionResponse r = sessionService.create(plan.getId(), req(monday, "06:30", 1400, SessionIntensity.MEDIUM, groom.getId()),
                auth(trainer));

        assertThat(r.status()).isEqualTo(SessionStatus.PLANNED);
        assertThat(r.sessionDate()).isEqualTo(monday);
        assertThat(r.shift()).isEqualTo(ShiftType.MORNING);
        assertThat(r.startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(r.endTime()).isEqualTo(LocalTime.of(12, 0));
        assertThat(r.distanceM()).isEqualTo(1400);
        assertThat(r.volume()).isEqualTo("3 vòng");
        assertThat(r.surface()).isEqualTo(Surface.DIRT);
        assertThat(r.intensity()).isEqualTo(SessionIntensity.MEDIUM);
        assertThat(r.groomId()).isEqualTo(groom.getId());
        assertThat(r.warnings()).isEmpty();
        assertThat(sessions.findById(r.id())).isPresent();
    }

    @Test
    void assignedGroomIsNotifiedWhenTheSessionIsCreated() {
        sessionService.create(plan.getId(), req(monday, "06:30", 1400, SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        assertThat(titlesOf(groom)).contains("Bạn được giao chuẩn bị ngựa cho buổi tập");
    }

    @Test
    void dateOutsideThePlanIsRejected() {
        assertRejected(() -> add(plan.getEndDate().plusDays(1), 1200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "trong thời gian");
        assertRejected(() -> add(plan.getStartDate().minusDays(1), 1200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "trong thời gian");
    }

    @Test
    void distanceOutOfRangeIsRejected() {
        assertRejected(() -> add(monday, 150, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "200 đến 5000");
        assertRejected(() -> add(monday, 5200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "200 đến 5000");
    }

    @Test
    void closedPlanRejectsNewSessions() {
        plan.setStatus(PlanStatus.CLOSED);
        assertRejected(() -> add(monday, 1200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "đã đóng");
    }

    @Test
    void onlyTheResponsibleTrainerAddsSessions() {
        assertRejected(() -> sessionService.create(plan.getId(), req(monday, 1200, SessionIntensity.LIGHT), auth(otherTrainer)),
                HttpStatus.FORBIDDEN, "phụ trách");
    }

    @Test
    void unknownPlanIsNotFound() {
        assertRejected(() -> sessionService.create(99999L, req(monday, 1200, SessionIntensity.LIGHT), auth(trainer)),
                HttpStatus.NOT_FOUND, "giáo án");
    }

    @Test
    void groomMustBeAnActiveGroom() {
        assertRejected(() -> sessionService.create(plan.getId(), req(monday, "07:00", 1200, SessionIntensity.LIGHT, vet.getId()),
                auth(trainer)), HttpStatus.BAD_REQUEST, "không phải Groom");
        otherGroom.setActive(false);
        assertRejected(() -> sessionService.create(plan.getId(), req(monday, "07:00", 1200, SessionIntensity.LIGHT, otherGroom.getId()),
                auth(trainer)), HttpStatus.BAD_REQUEST, "không phải Groom");
        assertRejected(() -> sessionService.create(plan.getId(), req(monday, "07:00", 1200, SessionIntensity.LIGHT, 99999L),
                auth(trainer)), HttpStatus.NOT_FOUND, "Groom");
    }

    // ---- giới hạn trong ngày, nghỉ, tải tuần, điều kiện ngựa -------------------------------------------

    @Test
    void thirdSessionOfTheDayIsRejectedButCanceledOnesDoNotCount() {
        add(monday, 1000, SessionIntensity.LIGHT);
        TrainingSessionResponse second = add(monday, 1000, SessionIntensity.LIGHT);
        assertRejected(() -> add(monday, 1000, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "tối đa 2 buổi");

        sessionService.cancel(second.id(), "Mưa", auth(trainer));
        assertThat(add(monday, 1000, SessionIntensity.LIGHT).status()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void onlyOneHeavySessionPerDay() {
        add(monday, 1000, SessionIntensity.HEAVY);
        assertRejected(() -> add(monday, 1000, SessionIntensity.HEAVY), HttpStatus.BAD_REQUEST, "1 buổi Nặng");
        assertThat(add(monday, 1000, SessionIntensity.MEDIUM).intensity()).isEqualTo(SessionIntensity.MEDIUM);
    }

    @Test
    void heavySessionsNeedFortyEightHoursBetweenThem() {
        sessionService.create(plan.getId(), req(monday, "08:00", 1000, SessionIntensity.HEAVY, null), auth(trainer));
        assertRejected(() -> sessionService.create(plan.getId(), req(monday.plusDays(1), "08:00", 1000, SessionIntensity.HEAVY, null),
                auth(trainer)), HttpStatus.BAD_REQUEST, "48 giờ");
        assertThat(sessionService.create(plan.getId(), req(monday.plusDays(2), "08:00", 1000, SessionIntensity.HEAVY, null),
                auth(trainer)).status()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void weeklyDistanceMayRiseByTwentyPercentOnly() {
        TrainingPlan earlier = plan(horse, TrainingPhase.BUILD, monday.minusDays(14), monday.minusDays(1));
        session(earlier, monday.minusDays(7), LocalTime.of(6, 0), 5000, SessionIntensity.LIGHT, SessionStatus.DONE);
        session(earlier, monday.minusDays(5), LocalTime.of(6, 0), 5000, SessionIntensity.LIGHT, SessionStatus.DONE);
        plan.setStartDate(monday.minusDays(14));
        plan.setEndDate(monday.plusDays(20));

        // Tuần trước 10.000 m nên tuần này tối đa 12.000 m.
        add(monday, 5000, SessionIntensity.LIGHT);
        add(monday.plusDays(1), 5000, SessionIntensity.LIGHT);
        assertThat(add(monday.plusDays(2), 2000, SessionIntensity.LIGHT).distanceM()).isEqualTo(2000); // đúng 12.000 m
        assertRejected(() -> add(monday.plusDays(3), 1200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "12000 m");
        assertRejected(() -> add(monday.plusDays(3), 200, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "12000 m");
    }

    @Test
    void conditionsOfTheHorseLimitTheIntensity() {
        horse.setHealthStatus(HealthStatus.MONITORING);
        assertRejected(() -> add(monday, 1000, SessionIntensity.MEDIUM), HttpStatus.BAD_REQUEST, "chỉ được xếp buổi tập Nhẹ");
        assertThat(add(monday, 1000, SessionIntensity.LIGHT).status()).isEqualTo(SessionStatus.PLANNED);

        horse.setHealthStatus(HealthStatus.ELIGIBLE);
        horse.setTrainingLocked(true);
        assertRejected(() -> add(monday.plusDays(1), 1000, SessionIntensity.HEAVY), HttpStatus.BAD_REQUEST, "khoá huấn luyện");

        horse.setTrainingLocked(false);
        horse.setBirthDate(today.minusYears(1));
        assertRejected(() -> add(monday.plusDays(2), 1000, SessionIntensity.HEAVY), HttpStatus.BAD_REQUEST, "dưới 2 tuổi");
    }

    @Test
    void horseThatBecameInjuredGetsNoSessions() {
        horse.setHealthStatus(HealthStatus.INJURED);
        assertRejected(() -> add(monday, 1000, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "Chấn thương");
    }

    @Test
    void distanceAboveTheTemplateIsSavedWithAWarning() {
        TrainingSessionResponse r = add(monday, 2400, SessionIntensity.LIGHT);
        assertThat(r.status()).isEqualTo(SessionStatus.PLANNED);
        assertThat(r.warnings()).singleElement().satisfies(w -> assertThat(w).contains("2400 m").contains("giáo án mẫu"));
        assertThat(add(monday.plusDays(1), 1200, SessionIntensity.LIGHT).warnings()).isEmpty();
    }

    // ---- dời, huỷ, giao Groom --------------------------------------------------------------------------

    @Test
    void movingASessionToAnotherValidDateWorks() {
        TrainingSessionResponse created = add(monday, 1200, SessionIntensity.LIGHT);
        TrainingSessionResponse moved = sessionService.update(created.id(),
                req(monday.plusDays(3), "14:00", 1500, SessionIntensity.MEDIUM, null), auth(trainer));

        assertThat(moved.sessionDate()).isEqualTo(monday.plusDays(3));
        assertThat(moved.shift()).isEqualTo(ShiftType.AFTERNOON);
        assertThat(moved.startTime()).isEqualTo(LocalTime.of(13, 0));
        assertThat(moved.intensity()).isEqualTo(SessionIntensity.MEDIUM);
        assertThat(sessions.findById(created.id()).orElseThrow().getSessionDate()).isEqualTo(monday.plusDays(3));
    }

    @Test
    void movingIsCheckedAgainstTheSameLimitsAndIgnoresTheSessionItself() {
        TrainingSessionResponse heavy = sessionService.create(plan.getId(), req(monday, "08:00", 1000, SessionIntensity.HEAVY, null),
                auth(trainer));
        sessionService.create(plan.getId(), req(monday.plusDays(2), "08:00", 1000, SessionIntensity.HEAVY, null), auth(trainer));

        // Sửa ngay trong cùng ca không bị coi là trùng chính nó (08:00 thứ Hai cách 08:00 thứ Tư đúng 48 giờ).
        assertThat(sessionService.update(heavy.id(), req(monday, "07:00", 900, SessionIntensity.HEAVY, null), auth(trainer)).distanceM())
                .isEqualTo(900);
        // Dời sát buổi Nặng còn lại thì bị chặn.
        assertRejected(() -> sessionService.update(heavy.id(), req(monday.plusDays(1), "08:00", 1000, SessionIntensity.HEAVY, null),
                auth(trainer)), HttpStatus.BAD_REQUEST, "48 giờ");
    }

    @Test
    void onlyPlannedSessionsCanBeChanged() {
        TrainingSession done = session(plan, today, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);
        assertRejected(() -> sessionService.update(done.getId(), req(monday, 1000, SessionIntensity.LIGHT), auth(trainer)),
                HttpStatus.BAD_REQUEST, "Đã lên lịch");
        assertRejected(() -> sessionService.cancel(done.getId(), "x", auth(trainer)), HttpStatus.BAD_REQUEST, "Đã lên lịch");
        assertRejected(() -> sessionService.assignGroom(done.getId(), groom.getId(), auth(trainer)), HttpStatus.BAD_REQUEST, "Đã lên lịch");
    }

    @Test
    void cancelKeepsTheReasonAndNotifiesTheGroom() {
        TrainingSessionResponse created = sessionService.create(plan.getId(),
                req(monday, "06:30", 1200, SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        TrainingSessionResponse canceled = sessionService.cancel(created.id(), "  Mưa to ", auth(trainer));

        assertThat(canceled.status()).isEqualTo(SessionStatus.CANCELED);
        assertThat(canceled.cancelReason()).isEqualTo("Mưa to");
        assertThat(titlesOf(groom)).contains("Buổi tập đã bị huỷ");
    }

    @Test
    void assigningAGroomNotifiesTheNewAndTheOldOne() {
        TrainingSessionResponse created = sessionService.create(plan.getId(),
                req(monday, "06:30", 1200, SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        TrainingSessionResponse assigned = sessionService.assignGroom(created.id(), otherGroom.getId(), auth(trainer));

        assertThat(assigned.groomId()).isEqualTo(otherGroom.getId());
        assertThat(titlesOf(otherGroom)).contains("Bạn được giao chuẩn bị ngựa cho buổi tập");
        assertThat(titlesOf(groom)).contains("Buổi tập đã giao cho Groom khác");
    }

    @Test
    void assigningTheSameGroomAgainSendsNothingNew() {
        TrainingSessionResponse created = sessionService.create(plan.getId(),
                req(monday, "06:30", 1200, SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        int before = titlesOf(groom).size();
        sessionService.assignGroom(created.id(), groom.getId(), auth(trainer));
        assertThat(titlesOf(groom)).hasSize(before);
    }

    @Test
    void assigningANonGroomIsRejected() {
        TrainingSessionResponse created = add(monday, 1200, SessionIntensity.LIGHT);
        assertRejected(() -> sessionService.assignGroom(created.id(), vet.getId(), auth(trainer)), HttpStatus.BAD_REQUEST, "không phải Groom");
    }

    // ---- bảng lịch ngày --------------------------------------------------------------------------------

    @Test
    void boardListsTheDayOrderedByTimeWithUntimedLast() {
        sessionService.create(plan.getId(), req(monday, "16:00", 1000, SessionIntensity.LIGHT, null), auth(trainer));
        session(plan, monday, null, 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED); // buổi cũ chưa có giờ
        Horse second = horse("HF2030", "Cánh Gió", 5, HealthStatus.ELIGIBLE);
        TrainingPlan p2 = plan(second, TrainingPhase.BASE, today, today.plusDays(60));
        session(p2, monday, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(p2, monday.plusDays(1), LocalTime.of(5, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        List<TrainingSessionResponse> board = sessionService.board(monday, auth(trainer));
        assertThat(board).extracting(TrainingSessionResponse::startTime).containsExactly(LocalTime.of(6, 0), LocalTime.of(13, 0), null);
    }

    @Test
    void groomSeesOnlySessionsOfHorsesInTheirOwnStalls() {
        Horse foreign = horse("HF2031", "Của Groom Khác", 5, HealthStatus.ELIGIBLE);
        foreign.getStall().setGroom(otherGroom);
        TrainingPlan p2 = plan(foreign, TrainingPhase.BASE, today, today.plusDays(60));
        add(monday, 1000, SessionIntensity.LIGHT);
        session(p2, monday, LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        assertThat(sessionService.board(monday, auth(groom))).extracting(TrainingSessionResponse::horseId).containsExactly(horse.getId());
        assertThat(sessionService.board(monday, auth(otherGroom))).extracting(TrainingSessionResponse::horseId).containsExactly(foreign.getId());
        assertThat(sessionService.board(monday, auth(manager))).hasSize(2);
    }

    @Test
    void boardDefaultsToToday() {
        todays(null, SessionIntensity.LIGHT);
        assertThat(sessionService.board(null, auth(trainer))).hasSize(1);
    }

    // ---- hoàn thành ------------------------------------------------------------------------------------

    @Test
    void assignedGroomMarksTodaysSessionDone() {
        TrainingSession created = todays(groom, SessionIntensity.LIGHT);
        TrainingSessionResponse done = sessionService.complete(created.getId(), auth(groom));

        assertThat(done.status()).isEqualTo(SessionStatus.DONE);
        assertThat(done.completedAt()).isNotNull();
    }

    @Test
    void anotherGroomCannotCompleteTheSession() {
        TrainingSession created = todays(groom, SessionIntensity.LIGHT);
        assertRejected(() -> sessionService.complete(created.getId(), auth(otherGroom)), HttpStatus.FORBIDDEN, "phụ trách");
    }

    @Test
    void responsibleTrainerMayCompleteAndFutureSessionsMayNot() {
        TrainingSession todays = todays(null, SessionIntensity.LIGHT);
        assertThat(sessionService.complete(todays.getId(), auth(trainer)).status()).isEqualTo(SessionStatus.DONE);

        TrainingSessionResponse future = add(monday, 1200, SessionIntensity.LIGHT);
        assertRejected(() -> sessionService.complete(future.id(), auth(trainer)), HttpStatus.BAD_REQUEST, "Chưa đến ngày tập");
    }

    @Test
    void aSessionCanBeCompletedOnlyOnce() {
        TrainingSession todays = todays(null, SessionIntensity.LIGHT);
        sessionService.complete(todays.getId(), auth(trainer));
        assertRejected(() -> sessionService.complete(todays.getId(), auth(trainer)), HttpStatus.BAD_REQUEST, "Đã lên lịch");
    }

    // ---- đánh giá --------------------------------------------------------------------------------------

    private TrainingSession doneSession(long hoursAgo) {
        TrainingSession s = session(plan, today, LocalTime.of(6, 0), 1200, SessionIntensity.MEDIUM, SessionStatus.DONE);
        s.setCompletedAt(hoursAgo(hoursAgo));
        return sessions.save(s);
    }

    @Test
    void trainerEvaluatesInTimeWithCommentAndVideoLinks() {
        TrainingSession s = doneSession(10);
        TrainingSessionResponse r = sessionService.evaluate(s.getId(),
                new EvaluateSessionRequest(4, "Phi nước đại đều", List.of("https://v.test/1", " https://v.test/2 ", "https://v.test/1")),
                auth(trainer));

        assertThat(r.rating()).isEqualTo(4);
        assertThat(r.trainerComment()).isEqualTo("Phi nước đại đều");
        assertThat(r.evaluatedAt()).isNotNull();
        assertThat(r.videoUrls()).containsExactly("https://v.test/1", "https://v.test/2");
    }

    @Test
    void ownerIsNotifiedWithRatingAndLinkWhenSessionIsEvaluated() {
        TrainingSession s = doneSession(5);
        sessionService.evaluate(s.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer));

        var mine = notifications.findByUser_IdOrderByIdDesc(owner.getId(), org.springframework.data.domain.PageRequest.of(0, 10));
        assertThat(mine).singleElement().satisfies(n -> {
            assertThat(n.getTitle()).contains("đã được đánh giá");
            assertThat(n.getContent()).contains("4/5");
            assertThat(n.getLink()).isEqualTo("/owner/training-sessions/" + s.getId());
        });
        assertThat(titlesOf(otherTrainer)).isEmpty();
    }

    @Test
    void otherOwnerIsNotNotifiedAndFailedEvaluationSendsNothing() {
        User otherOwner = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        TrainingSession s = doneSession(5);
        sessionService.evaluate(s.getId(), new EvaluateSessionRequest(3, null, null), auth(trainer));
        assertThat(titlesOf(otherOwner)).isEmpty();

        TrainingSession late = doneSession(49);
        int before = titlesOf(owner).size();
        assertRejected(() -> sessionService.evaluate(late.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "quá 48 giờ");
        assertThat(titlesOf(owner)).hasSize(before);
    }

    @Test
    void horseWithoutOwnerStillEvaluates() {
        horse.setOwner(null);
        horses.save(horse);
        TrainingSession s = doneSession(5);
        assertThat(sessionService.evaluate(s.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer)).rating()).isEqualTo(4);
    }

    @Test
    void evaluationWithoutCommentOrVideosIsFine() {
        TrainingSession s = doneSession(1);
        TrainingSessionResponse r = sessionService.evaluate(s.getId(), new EvaluateSessionRequest(3, "  ", null), auth(trainer));
        assertThat(r.trainerComment()).isNull();
        assertThat(r.videoUrls()).isEmpty();
    }

    @Test
    void evaluationAfterFortyEightHoursIsRejected() {
        TrainingSession late = doneSession(49);
        assertRejected(() -> sessionService.evaluate(late.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "quá 48 giờ");
        TrainingSession justInTime = doneSession(47);
        assertThat(sessionService.evaluate(justInTime.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer)).rating()).isEqualTo(4);
    }

    @Test
    void aSessionIsEvaluatedOnlyOnce() {
        TrainingSession s = doneSession(2);
        sessionService.evaluate(s.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer));
        assertRejected(() -> sessionService.evaluate(s.getId(), new EvaluateSessionRequest(5, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "đã được đánh giá");
    }

    @Test
    void ratingMustBeBetweenOneAndFive() {
        TrainingSession s = doneSession(2);
        assertRejected(() -> sessionService.evaluate(s.getId(), new EvaluateSessionRequest(0, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "từ 1 đến 5");
        assertRejected(() -> sessionService.evaluate(s.getId(), new EvaluateSessionRequest(6, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "từ 1 đến 5");
    }

    @Test
    void onlyDoneSessionsAreEvaluatedAndOnlyByTheResponsibleTrainer() {
        TrainingSession planned = session(plan, monday, null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertRejected(() -> sessionService.evaluate(planned.getId(), new EvaluateSessionRequest(4, null, null), auth(trainer)),
                HttpStatus.BAD_REQUEST, "tập xong");
        TrainingSession done = doneSession(2);
        assertRejected(() -> sessionService.evaluate(done.getId(), new EvaluateSessionRequest(4, null, null), auth(otherTrainer)),
                HttpStatus.FORBIDDEN, "phụ trách");
    }

    @Test
    void sessionDetailIsVisibleToTheOwnerOfTheHorseOnly() {
        TrainingSession s = doneSession(2);
        assertThat(sessionService.get(s.getId(), auth(owner)).id()).isEqualTo(s.getId());
        User stranger = user("owner2@flow2.test", RoleCode.HORSE_OWNER);
        assertRejected(() -> sessionService.get(s.getId(), auth(stranger)), HttpStatus.FORBIDDEN, "ngựa của mình");
        assertRejected(() -> sessionService.get(99999L, auth(owner)), HttpStatus.NOT_FOUND, "buổi tập");
    }
    @Test
    void emergencyLockCancelsDemandingSessionsAndReportsInProgressSessions() throws Exception {
        var demanding = add(monday, 1000, SessionIntensity.MEDIUM);
        var light = add(monday.plusDays(1), 1000, SessionIntensity.LIGHT);

        TrainingSession current = session(plan, today, null, 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertThat(sessionService.start(current.getId(), auth(trainer)).status()).isEqualTo(SessionStatus.IN_PROGRESS);

        var result = emergencyLocks.place(horse.getId(), vet.getId(), "Nghi chấn thương gân");
        assertThat(result.inProgressSessionIds()).containsExactly(current.getId());
        assertThat(result.warnings()).isNotEmpty();
        assertThat(sessionService.cancel(current.getId(), "Dừng theo yêu cầu bác sĩ", auth(trainer)).status())
                .isEqualTo(SessionStatus.CANCELED);
        assertThat(result.medicalRecordId()).isNotNull();
        assertThat(result.canceledSessions()).isEqualTo(1);
        assertThat(sessions.findById(demanding.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(sessions.findById(light.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThatThrownBy(() -> add(monday.plusDays(2), 1000, SessionIntensity.HEAVY))
                .hasMessageContaining("khoá");
        assertThatThrownBy(() -> emergencyLocks.lift(horse.getId(), vet.getId(), "Chưa khám"))
                .hasMessageContaining("tái khám");
        treatment.record(horse.getId(), auth(vet), json.readValue("""
                {"diagnosis":"Đã bình phục","recovered":true}
                """, com.rtms.dto.request.TreatmentExamRequest.class));
        assertThat(emergencyLocks.lift(horse.getId(), vet.getId(), "Đã khám lại").trainingLocked()).isFalse();
        assertThat(sessionService.get(demanding.id(), auth(trainer)).status()).isEqualTo(SessionStatus.CANCELED);
        assertThat(add(monday.plusDays(2), 1000, SessionIntensity.MEDIUM).status()).isEqualTo(SessionStatus.PLANNED);
    }


    // ---- flow2-backend-fixes: huỷ và hoàn thành theo sức khoẻ ngựa (F2-02) ---------------------------------

    private TrainingSession running(SessionIntensity intensity) {
        TrainingSession s = session(plan, today, LocalTime.of(8, 0), 1200, intensity, SessionStatus.IN_PROGRESS);
        s.setShift(ShiftType.MORNING);
        s.setGroom(groom);
        return sessions.save(s);
    }

    private void health(HealthStatus status) {
        horse.setHealthStatus(status);
        horses.save(horse);
    }

    @Test
    void heavyInProgressSessionCanBeCanceledWhenTheHorseBecomesMonitoring() {
        TrainingSession s = running(SessionIntensity.HEAVY);
        health(HealthStatus.MONITORING);
        TrainingSessionResponse r = sessionService.cancel(s.getId(), "Ngựa cần theo dõi", auth(trainer));
        assertThat(r.status()).isEqualTo(SessionStatus.CANCELED);
        assertThat(r.cancelReason()).isEqualTo("Ngựa cần theo dõi");
    }

    @Test
    void mediumInProgressSessionCanBeCanceledWhenTheHorseBecomesMonitoring() {
        TrainingSession s = running(SessionIntensity.MEDIUM);
        health(HealthStatus.MONITORING);
        assertThat(sessionService.cancel(s.getId(), "Theo dõi", auth(trainer)).status()).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void demandingPlannedSessionOfTodayCanBeCanceledWhenTheHorseIsMonitoring() {
        TrainingSession s = todays(groom, SessionIntensity.MEDIUM);
        health(HealthStatus.MONITORING);
        assertThat(sessionService.cancel(s.getId(), "Theo dõi", auth(trainer)).status()).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void lightPlannedSessionOfTodayIsNotAnExceptionForMonitoring() {
        TrainingSession s = todays(groom, SessionIntensity.LIGHT);
        health(HealthStatus.MONITORING);
        assertThatThrownBy(() -> sessionService.cancel(s.getId(), "Theo dõi", auth(trainer))).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
            assertThat(((com.rtms.exception.ApiException) e).getCode()).isEqualTo("TRAINING_DAY_LOCKED");
        });
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void anotherTrainerCannotCancelBecauseOfMonitoring() {
        TrainingSession s = running(SessionIntensity.HEAVY);
        health(HealthStatus.MONITORING);
        assertRejected(() -> sessionService.cancel(s.getId(), "Theo dõi", auth(otherTrainer)), HttpStatus.FORBIDDEN, "phụ trách");
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
    }

    @Test
    void injuredOrQuarantinedHorseBlocksCompleteForEveryIntensity() {
        for (HealthStatus unfit : List.of(HealthStatus.INJURED, HealthStatus.QUARANTINE)) {
            for (SessionIntensity intensity : SessionIntensity.values()) {
                TrainingSession s = running(intensity);
                health(unfit);
                assertRejected(() -> sessionService.complete(s.getId(), auth(trainer)), HttpStatus.CONFLICT, "");
                assertRejected(() -> sessionService.complete(s.getId(), auth(groom)), HttpStatus.CONFLICT, "");
                assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
                // Vẫn thoát được bằng cách huỷ.
                assertThat(sessionService.cancel(s.getId(), "Sức khoẻ", auth(trainer)).status()).isEqualTo(SessionStatus.CANCELED);
            }
        }
    }

    @Test
    void lockedHorseStillCompletesALightSessionButNotMediumOrHeavy() {
        horse.setTrainingLocked(true);
        horses.save(horse);
        TrainingSession light = running(SessionIntensity.LIGHT);
        assertThat(sessionService.complete(light.getId(), auth(groom)).status()).isEqualTo(SessionStatus.DONE);

        for (SessionIntensity intensity : List.of(SessionIntensity.MEDIUM, SessionIntensity.HEAVY)) {
            TrainingSession s = running(intensity);
            assertRejected(() -> sessionService.complete(s.getId(), auth(trainer)), HttpStatus.CONFLICT, "");
            assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.IN_PROGRESS);
        }
    }

    @Test
    void monitoringHorseDoesNotBlockCompletingAMediumSession() {
        TrainingSession s = running(SessionIntensity.MEDIUM);
        health(HealthStatus.MONITORING);
        TrainingSessionResponse r = sessionService.complete(s.getId(), auth(trainer));
        assertThat(r.status()).isEqualTo(SessionStatus.DONE);
        assertThat(r.completedAt()).isNotNull();
    }

    // ---- flow2-backend-fixes: hồi quy khoá tập (F2-03) -----------------------------------------------------

    @Test
    void lockedHorseSchedulesStartsAndCompletesLightSessionsButNotDemandingOnes() {
        TrainingSession lightToday = todays(groom, SessionIntensity.LIGHT);
        horse.setTrainingLocked(true);
        horses.save(horse);

        assertThat(add(monday, 1000, SessionIntensity.LIGHT).status()).isEqualTo(SessionStatus.PLANNED);
        assertRejected(() -> add(monday.plusDays(1), 1000, SessionIntensity.MEDIUM), HttpStatus.BAD_REQUEST, "khoá");
        assertRejected(() -> add(monday.plusDays(1), 1000, SessionIntensity.HEAVY), HttpStatus.BAD_REQUEST, "khoá");

        assertThat(sessionService.start(lightToday.getId(), auth(groom)).status()).isEqualTo(SessionStatus.IN_PROGRESS);
        assertThat(sessionService.complete(lightToday.getId(), auth(groom)).status()).isEqualTo(SessionStatus.DONE);

        TrainingSession heavyToday = session(plan, today, LocalTime.of(13, 0), 1200, SessionIntensity.HEAVY, SessionStatus.PLANNED);
        assertThatThrownBy(() -> sessionService.start(heavyToday.getId(), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isIn(HttpStatus.CONFLICT, HttpStatus.BAD_REQUEST));
    }

    @Test
    void injuredOrQuarantinedHorseCannotBeScheduledOrStartedAtAnyIntensity() {
        for (HealthStatus unfit : List.of(HealthStatus.INJURED, HealthStatus.QUARANTINE)) {
            health(HealthStatus.ELIGIBLE);
            TrainingSession today1 = todays(groom, SessionIntensity.LIGHT);
            health(unfit);
            assertRejected(() -> add(monday, 1000, SessionIntensity.LIGHT), HttpStatus.BAD_REQUEST, "");
            assertThatThrownBy(() -> sessionService.start(today1.getId(), auth(trainer)))
                    .satisfies(e -> assertThat(statusOf(e)).isIn(HttpStatus.CONFLICT, HttpStatus.BAD_REQUEST));
            assertThat(sessions.findById(today1.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
            sessionService.cancel(today1.getId(), "Sức khoẻ", auth(trainer));
        }
    }

    // ---- flow2-backend-fixes: đổi Groom theo ngày (F2-05) ---------------------------------------------------

    @Test
    void groomOfAPastPlannedSessionCannotBeChanged() {
        TrainingSession past = session(plan, today.minusDays(1), LocalTime.of(8, 0), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        past.setShift(ShiftType.MORNING);
        past.setGroom(groom);
        sessions.save(past);
        assertRejected(() -> sessionService.assignGroom(past.getId(), otherGroom.getId(), auth(trainer)), HttpStatus.BAD_REQUEST, "");
        assertThat(sessions.findById(past.getId()).orElseThrow().getGroom().getId()).isEqualTo(groom.getId());
    }

    @Test
    void sameDayGroomChangeMovesTheRightsToTheNewGroom() {
        TrainingSession s = todays(groom, SessionIntensity.LIGHT);
        assertThat(sessionService.assignGroom(s.getId(), otherGroom.getId(), auth(trainer)).groomId()).isEqualTo(otherGroom.getId());

        assertRejected(() -> sessionService.start(s.getId(), auth(groom)), HttpStatus.FORBIDDEN, "");
        assertRejected(() -> sessionService.complete(s.getId(), auth(groom)), HttpStatus.FORBIDDEN, "");
        assertThat(sessionService.start(s.getId(), auth(otherGroom)).status()).isEqualTo(SessionStatus.IN_PROGRESS);
        assertThat(sessionService.complete(s.getId(), auth(otherGroom)).status()).isEqualTo(SessionStatus.DONE);
    }
}
