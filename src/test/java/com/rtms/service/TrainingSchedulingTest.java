package com.rtms.service;

import com.rtms.config.ClockConfig;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.*;
import com.rtms.entity.enums.*;
import com.rtms.repository.RoutineExamRoundRepository;
import com.rtms.repository.TrainingShiftSlotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * flow2-shift-booking: đặt theo ca, ngày làm việc, hạn D-1, khoá ngày tập, một HLV giữ ca và tối đa 3 ngựa, trả ca,
 * huỷ khẩn cấp, đổi HLV, buổi cũ, cảnh báo khám định kỳ. "Hôm nay" là {@link #TODAY} (Thứ Tư, Clock cố định).
 */
class TrainingSchedulingTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;
    @Autowired TrainingShiftSlotRepository slots;
    @Autowired EmergencyTrainingLockService emergencyLocks;
    @Autowired ResponsibleStaffService staffService;
    @Autowired HorseService horseService;
    @Autowired RoutineExamRoundRepository rounds;
    @Autowired TrainingSettings settings;
    @Autowired TrainingShiftService shiftService;

    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(60));
    }

    // ---- hàm hỗ trợ ----------------------------------------------------------------------------------

    private SaveTrainingSessionRequest req(LocalDate date, ShiftType shift) {
        return new SaveTrainingSessionRequest(date, shift, 1200, null, Surface.TURF, SessionIntensity.LIGHT, null);
    }

    private TrainingSessionResponse book(TrainingPlan p, LocalDate date, ShiftType shift, User by) {
        return sessionService.create(p.getId(), req(date, shift), auth(by));
    }

    /** Thêm một ngựa do {@code hlv} phụ trách, có giáo án đang chạy. */
    private TrainingPlan extraHorse(String code, User hlv) {
        Horse h = horse(code, "Ngựa " + code, 4, HealthStatus.ELIGIBLE);
        h.setTrainer(hlv);
        horses.save(h);
        return plan(h, TrainingPhase.BASE, TODAY, TODAY.plusDays(60));
    }

    private void assertRejected(Runnable call, HttpStatus status, String code, String message) {
        assertThatThrownBy(call::run).satisfies(e -> {
            assertThat(statusOf(e)).isEqualTo(status);
            assertThat(((com.rtms.exception.ApiException) e).getCode()).isEqualTo(code);
        }).hasMessageContaining(message);
    }

    private long active(LocalDate date, ShiftType shift) {
        return sessions.findOccupying(date, TrainingShiftService.OCCUPYING).stream()
                .filter(s -> TrainingShiftService.shiftOf(s) == shift).count();
    }

    private boolean held(LocalDate date, ShiftType shift) {
        return slots.lockHolderReadOnly(date, shift.name()).isPresent();
    }

    // ---- 6.1 đặt theo ca -----------------------------------------------------------------------------

    @Test
    void morningAndAfternoonSessionsGetTimesFromTheShift() {
        TrainingSessionResponse morning = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        assertThat(morning.shift()).isEqualTo(ShiftType.MORNING);
        assertThat(morning.startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(morning.endTime()).isEqualTo(LocalTime.NOON);
        assertThat(morning.status()).isEqualTo(SessionStatus.PLANNED);

        TrainingSessionResponse afternoon = book(plan, THURSDAY, ShiftType.AFTERNOON, trainer);
        assertThat(afternoon.startTime()).isEqualTo(LocalTime.of(13, 0));
        assertThat(afternoon.endTime()).isEqualTo(LocalTime.of(17, 0));
    }

    @Test
    void movingToAnotherShiftRecomputesTimes() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        TrainingSessionResponse moved = sessionService.update(s.id(), req(FRIDAY, ShiftType.AFTERNOON), auth(trainer));
        assertThat(moved.sessionDate()).isEqualTo(FRIDAY);
        assertThat(moved.shift()).isEqualTo(ShiftType.AFTERNOON);
        assertThat(moved.startTime()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test
    void managerBooksOnBehalfAndTheShiftIsHeldForTheHorsesTrainer() {
        book(plan, THURSDAY, ShiftType.MORNING, manager);
        assertThat(slots.lockHolderReadOnly(THURSDAY, "MORNING")).contains(trainer.getId());

        TrainingPlan otherPlan = extraHorse("HF2002", otherTrainer);
        assertRejected(() -> book(otherPlan, THURSDAY, ShiftType.MORNING, manager), HttpStatus.CONFLICT, "SHIFT_HELD", "Head Trainer khác");
    }

    // ---- 6.2 luật ngày -------------------------------------------------------------------------------

    @Test
    void sundayIsRefusedButMondayAfterSaturdayIsAllowed() {
        assertThatThrownBy(() -> book(plan, SUNDAY, ShiftType.MORNING, trainer))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST)).hasMessageContaining("Chủ nhật");
        assertThat(SUNDAY.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.SUNDAY);
        assertThat(book(plan, SATURDAY, ShiftType.MORNING, trainer).sessionDate()).isEqualTo(SATURDAY);
        assertThat(book(plan, MONDAY, ShiftType.MORNING, trainer).sessionDate()).isEqualTo(MONDAY);
    }

    @Test
    void todayIsRefusedAndTomorrowIsAllowedAtAnyTimeOfDay() {
        assertThatThrownBy(() -> book(plan, TODAY, ShiftType.MORNING, trainer))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST)).hasMessageContaining("ít nhất một ngày");
        assertThat(book(plan, THURSDAY, ShiftType.MORNING, trainer).id()).isNotNull();
    }

    @Test
    void bookingDateUsesTheVietnamCalendarEvenWhenUtcIsStillOnThePreviousDay() {
        // 18:30 UTC ngày 1/6 là 01:30 ngày 2/6 giờ Việt Nam.
        Clock clock = Clock.fixed(Instant.parse("2026-06-01T18:30:00Z"), ClockConfig.VIETNAM);
        LocalDate vnToday = LocalDate.now(clock);
        assertThat(vnToday).isEqualTo(LocalDate.of(2026, 6, 2));
        assertThat(ClockConfig.VIETNAM).isEqualTo(new ClockConfig().clock().getZone());
        assertThatThrownBy(() -> TrainingRules.requireBookableDate(LocalDate.of(2026, 6, 2), vnToday))
                .hasMessageContaining("ít nhất một ngày");
        TrainingRules.requireBookableDate(LocalDate.of(2026, 6, 3), vnToday);
    }

    @Test
    void sameHorseCannotTakeTheSameShiftTwiceButCanTakeBothShifts() {
        book(plan, THURSDAY, ShiftType.MORNING, trainer);
        assertRejected(() -> book(plan, THURSDAY, ShiftType.MORNING, trainer), HttpStatus.CONFLICT,
                "SHIFT_ALREADY_BOOKED_FOR_HORSE", "đã có buổi tập");
        assertThat(book(plan, THURSDAY, ShiftType.AFTERNOON, trainer).shift()).isEqualTo(ShiftType.AFTERNOON);
    }

    @Test
    void missingShiftIsRejectedByValidation() {
        var validator = jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
        var violations = validator.validate(new SaveTrainingSessionRequest(THURSDAY, null, 1200, null, Surface.TURF,
                SessionIntensity.LIGHT, null));
        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("shift");
    }

    // ---- 5.1 người giữ ca và sức chứa -------------------------------------------------------------------

    @Test
    void firstBookingClaimsTheShiftAndAnotherTrainerIsRefused() {
        book(plan, THURSDAY, ShiftType.MORNING, trainer);
        assertThat(held(THURSDAY, ShiftType.MORNING)).isTrue();
        TrainingPlan otherPlan = extraHorse("HF2002", otherTrainer);
        assertRejected(() -> book(otherPlan, THURSDAY, ShiftType.MORNING, otherTrainer), HttpStatus.CONFLICT, "SHIFT_HELD", "giữ");
        // Ca chiều còn trống nên HLV khác đặt được.
        assertThat(book(otherPlan, THURSDAY, ShiftType.AFTERNOON, otherTrainer).shift()).isEqualTo(ShiftType.AFTERNOON);
    }

    @Test
    void theHolderMayBookAtMostThreeHorsesPerShift() {
        book(plan, THURSDAY, ShiftType.MORNING, trainer);
        book(extraHorse("HF2002", trainer), THURSDAY, ShiftType.MORNING, trainer);
        book(extraHorse("HF2003", trainer), THURSDAY, ShiftType.MORNING, trainer);
        TrainingPlan fourth = extraHorse("HF2004", trainer);
        assertRejected(() -> book(fourth, THURSDAY, ShiftType.MORNING, trainer), HttpStatus.CONFLICT, "SHIFT_FULL", "đủ 3 ngựa");
        assertThat(active(THURSDAY, ShiftType.MORNING)).isEqualTo(3);
    }

    @Test
    void capacityComesFromTheSettingAndDefaultsToThree() {
        assertThat(settings.maxHorsesPerShift()).isEqualTo(3);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("training.max_horses_per_shift"))).thenReturn(List.of("2"));
        assertThat(new TrainingSettings(jdbc).maxHorsesPerShift()).isEqualTo(2);

        var custom = new TrainingShiftService(slots, sessions, new TrainingSettings(jdbc), entityManager());
        book(plan, THURSDAY, ShiftType.MORNING, trainer);
        book(extraHorse("HF2002", trainer), THURSDAY, ShiftType.MORNING, trainer);
        assertRejected(() -> custom.claim(THURSDAY, ShiftType.MORNING, trainer, null), HttpStatus.CONFLICT, "SHIFT_FULL", "đủ 2 ngựa");
    }

    @Autowired jakarta.persistence.EntityManager em;

    private jakarta.persistence.EntityManager entityManager() {
        return em;
    }

    @Test
    void canceledSessionFreesAPlaceAndTheLastCancelReleasesTheShift() {
        TrainingSessionResponse a = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        TrainingSessionResponse b = book(p2, THURSDAY, ShiftType.MORNING, trainer);
        TrainingPlan other = extraHorse("HF2003", otherTrainer);

        sessionService.cancel(a.id(), "Mưa", auth(trainer));
        assertThat(held(THURSDAY, ShiftType.MORNING)).isTrue();
        assertRejected(() -> book(other, THURSDAY, ShiftType.MORNING, otherTrainer), HttpStatus.CONFLICT, "SHIFT_HELD", "giữ");

        sessionService.cancel(b.id(), "Mưa", auth(trainer));
        assertThat(held(THURSDAY, ShiftType.MORNING)).isFalse();
        assertThat(book(other, THURSDAY, ShiftType.MORNING, otherTrainer).shift()).isEqualTo(ShiftType.MORNING);
    }

    @Test
    void movingTheOnlySessionReleasesTheOldShiftAndHoldsTheNewOne() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        sessionService.update(s.id(), req(FRIDAY, ShiftType.AFTERNOON), auth(trainer));
        assertThat(held(THURSDAY, ShiftType.MORNING)).isFalse();
        assertThat(slots.lockHolderReadOnly(FRIDAY, "AFTERNOON")).contains(trainer.getId());
    }

    @Test
    void editingWithinTheSameShiftKeepsTheHold() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        sessionService.update(s.id(), new SaveTrainingSessionRequest(THURSDAY, ShiftType.MORNING, 1500, "x", Surface.DIRT,
                SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        assertThat(slots.lockHolderReadOnly(THURSDAY, "MORNING")).contains(trainer.getId());
        assertThat(active(THURSDAY, ShiftType.MORNING)).isEqualTo(1);
    }

    // ---- legacy: buổi cũ -----------------------------------------------------------------------------

    @Test
    void olderSessionWithoutShiftOccupiesTheShiftByItsStartTime() {
        TrainingSession legacy = session(plan, THURSDAY, LocalTime.of(9, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertThat(legacy.getShift()).isNull();
        TrainingPlan other = extraHorse("HF2002", otherTrainer);
        assertRejected(() -> book(other, THURSDAY, ShiftType.MORNING, otherTrainer), HttpStatus.CONFLICT, "SHIFT_HELD", "giữ");
        assertThat(book(other, THURSDAY, ShiftType.AFTERNOON, otherTrainer).shift()).isEqualTo(ShiftType.AFTERNOON);
        // Chính HLV của buổi cũ vẫn đặt thêm được, và buổi cũ chiếm một chỗ.
        TrainingPlan mine = extraHorse("HF2003", trainer);
        assertThat(book(mine, THURSDAY, ShiftType.MORNING, trainer).shift()).isEqualTo(ShiftType.MORNING);
        assertThat(active(THURSDAY, ShiftType.MORNING)).isEqualTo(2);
        assertThat(legacy.getStartTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void olderSessionOnSundayIsKeptButCannotMoveToAnotherSunday() {
        TrainingSession legacy = session(plan, SUNDAY, LocalTime.of(9, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertThat(sessions.findById(legacy.getId())).isPresent();
        assertThatThrownBy(() -> sessionService.update(legacy.getId(), req(SUNDAY.plusDays(7), ShiftType.MORNING), auth(trainer)))
                .hasMessageContaining("Chủ nhật");
    }

    // ---- 6.3 cảnh báo khám định kỳ ---------------------------------------------------------------------

    @Test
    void routineExamInTheSameShiftWarnsButStillSaves() {
        StableArea area = horse.getStall().getArea();
        rounds.save(new RoutineExamRound(area, THURSDAY, ShiftType.MORNING));
        TrainingSessionResponse same = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        assertThat(same.warnings()).anySatisfy(w -> assertThat(w).contains("khám định kỳ").contains("sáng"));
        assertThat(sessions.findById(same.id())).isPresent();

        TrainingSessionResponse other = book(plan, THURSDAY, ShiftType.AFTERNOON, trainer);
        assertThat(other.warnings()).noneMatch(w -> w.contains("khám định kỳ"));
    }

    // ---- 7 khoá ngày tập ------------------------------------------------------------------------------

    private TrainingSession onTheDay(SessionStatus status) {
        TrainingSession s = session(plan, TODAY, LocalTime.of(8, 0), 1200, SessionIntensity.LIGHT, status);
        s.setShift(ShiftType.MORNING);
        s.setEndTime(LocalTime.NOON);
        return sessions.save(s);
    }

    @Test
    void editAndMoveAreLockedFromTheTrainingDay() {
        TrainingSession s = onTheDay(SessionStatus.PLANNED);
        assertRejected(() -> sessionService.update(s.getId(), req(FRIDAY, ShiftType.MORNING), auth(trainer)),
                HttpStatus.CONFLICT, "TRAINING_DAY_LOCKED", "khoá");
        assertRejected(() -> sessionService.update(s.getId(), req(FRIDAY, ShiftType.MORNING), auth(manager)),
                HttpStatus.CONFLICT, "TRAINING_DAY_LOCKED", "khoá");
    }

    @Test
    void editIsAllowedUntilTheEndOfThePreviousDay() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        // Hôm nay (Thứ Tư) vẫn là "hôm trước" của Thứ Năm, dù đã 23:30.
        assertThat(sessionService.update(s.id(), req(FRIDAY, ShiftType.MORNING), auth(trainer)).sessionDate()).isEqualTo(FRIDAY);
    }

    @Test
    void cancelOnTheTrainingDayNeedsAHealthReason() {
        TrainingSession s = onTheDay(SessionStatus.PLANNED);
        assertRejected(() -> sessionService.cancel(s.getId(), "Bận", auth(trainer)), HttpStatus.CONFLICT, "TRAINING_DAY_LOCKED", "khoá");

        horse.setHealthStatus(HealthStatus.QUARANTINE);
        horses.save(horse);
        TrainingSessionResponse r = sessionService.cancel(s.getId(), "Cách ly", auth(trainer));
        assertThat(r.status()).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void cancelOnTheTrainingDayIsAllowedWhenTheHorseIsLocked() {
        TrainingSession s = onTheDay(SessionStatus.PLANNED);
        horse.setTrainingLocked(true);
        horses.save(horse);
        assertThat(sessionService.cancel(s.getId(), "Khoá", auth(trainer)).status()).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void groomMayChangeOnTheTrainingDayWhilePlannedButNotOnceStarted() {
        TrainingSession s = onTheDay(SessionStatus.PLANNED);
        assertThat(sessionService.assignGroom(s.getId(), otherGroom.getId(), auth(trainer)).groomId()).isEqualTo(otherGroom.getId());
        assertThat(titlesOf(otherGroom)).contains("Bạn được giao chuẩn bị ngựa cho buổi tập");

        TrainingSession running = session(plan, TODAY, LocalTime.of(13, 0), 1200, SessionIntensity.LIGHT, SessionStatus.IN_PROGRESS);
        assertThatThrownBy(() -> sessionService.assignGroom(running.getId(), otherGroom.getId(), auth(trainer)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    // ---- 7.2 lịch sử huỷ -------------------------------------------------------------------------------

    @Test
    void manualCancelRecordsWhoAndWhen() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        TrainingSessionResponse canceled = sessionService.cancel(s.id(), "Mưa to", auth(trainer));
        assertThat(canceled.cancelReason()).isEqualTo("Mưa to");
        assertThat(canceled.canceledByName()).isEqualTo(trainer.getFullName());
        assertThat(canceled.canceledAt()).isNotNull();
    }

    @Test
    void automaticCancelShowsTheSystemAsTheActor() {
        TrainingSessionResponse s = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(THURSDAY,
                ShiftType.MORNING, 1500, null, Surface.TURF, SessionIntensity.MEDIUM, null), auth(trainer));
        sessionService.cancelDemandingSessions(horse.getId(), "Ngựa bị khoá huấn luyện.");
        // Ngựa chưa bị khoá nên không huỷ; đặt khoá rồi huỷ lại.
        assertThat(sessions.findById(s.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        horse.setTrainingLocked(true);
        horses.save(horse);
        sessionService.cancelDemandingSessions(horse.getId(), "Ngựa bị khoá huấn luyện.");
        TrainingSession stored = sessions.findById(s.id()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(stored.getCanceledBy()).isNull();
        assertThat(stored.getCanceledAt()).isNotNull();
        assertThat(TrainingSessionResponse.of(stored, List.of(), null, false).canceledByName()).isEqualTo("Hệ thống");
    }

    // ---- 8 huỷ khẩn cấp phủ buổi Nhẹ --------------------------------------------------------------------

    private TrainingSession plannedLight(Horse h, TrainingPlan p, LocalDate date, ShiftType shift) {
        TrainingSession s = session(p, date, shift.start(), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        s.setShift(shift);
        s.setEndTime(shift.end());
        return sessions.save(s);
    }

    @Test
    void injuredHorseLosesLightSessionsAndOthersInTheShiftKeepTraining() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        TrainingSession mine = plannedLight(horse, plan, THURSDAY, ShiftType.MORNING);
        TrainingSession theirs = plannedLight(p2.getHorse(), p2, THURSDAY, ShiftType.MORNING);
        horse.setHealthStatus(HealthStatus.INJURED);
        horse.setTrainingLocked(true);
        horses.save(horse);

        assertThat(sessionService.cancelDemandingSessions(horse.getId(), "Chấn thương")).isEqualTo(1);
        assertThat(sessions.findById(mine.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(sessions.findById(theirs.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void plainTrainingLockKeepsLightSessionsButCancelsDemandingOnes() {
        TrainingSession light = plannedLight(horse, plan, THURSDAY, ShiftType.MORNING);
        TrainingSession heavy = session(plan, FRIDAY, LocalTime.of(8, 0), 1500, SessionIntensity.MEDIUM, SessionStatus.PLANNED);
        horse.setTrainingLocked(true);
        horses.save(horse);

        assertThat(sessionService.cancelDemandingSessions(horse.getId(), "Khoá")).isEqualTo(1);
        assertThat(sessions.findById(light.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(sessions.findById(heavy.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
    }

    @Test
    void emergencyCancelReleasesTheShiftWhenItBecomesEmpty() {
        TrainingSessionResponse s = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        horse.setHealthStatus(HealthStatus.QUARANTINE);
        horse.setTrainingLocked(true);
        horses.save(horse);
        assertThat(sessionService.cancelDemandingSessions(horse.getId(), "Cách ly")).isEqualTo(1);
        assertThat(sessions.findById(s.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(held(THURSDAY, ShiftType.MORNING)).isFalse();
    }

    @Test
    void nightlyJobAlsoCancelsLightSessionsOfInjuredHorsesWithoutALockRecord() {
        TrainingSession light = plannedLight(horse, plan, THURSDAY, ShiftType.MORNING);
        horse.setHealthStatus(HealthStatus.INJURED);
        horses.save(horse);
        assertThat(sessionService.cancelDemandingSessionsOfLockedHorses()).isEqualTo(1);
        assertThat(sessions.findById(light.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
    }

    // ---- 9 đổi HLV phụ trách ---------------------------------------------------------------------------

    @Test
    void reassigningAHorseCancelsItsFutureSessionsReleasesShiftsAndNotifiesTheNewTrainer() {
        TrainingSessionResponse a = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        TrainingSessionResponse b = book(plan, FRIDAY, ShiftType.AFTERNOON, trainer);
        TrainingSession done = session(plan, TODAY.minusDays(7), LocalTime.of(8, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);

        staffService.change(horse.getId(), otherTrainer.getId(), null, manager);

        for (Long id : List.of(a.id(), b.id())) {
            TrainingSession s = sessions.findById(id).orElseThrow();
            assertThat(s.getStatus()).isEqualTo(SessionStatus.CANCELED);
            assertThat(s.getCancelReason()).contains("Đổi Head Trainer");
            assertThat(s.getCanceledBy()).isNull();
        }
        assertThat(held(THURSDAY, ShiftType.MORNING)).isFalse();
        assertThat(held(FRIDAY, ShiftType.AFTERNOON)).isFalse();
        assertThat(sessions.findById(done.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.DONE);
        assertThat(titlesOf(otherTrainer)).anyMatch(t -> t.contains("Cần đặt lại lịch tập"));
    }

    @Test
    void handOverWhenATrainerIsDeactivatedCancelsFutureSessionsToo() {
        TrainingSessionResponse a = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        horseService.handOverTrainer(trainer.getId(), otherTrainer);
        assertThat(sessions.findById(a.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(held(THURSDAY, ShiftType.MORNING)).isFalse();
        assertThat(titlesOf(otherTrainer)).anyMatch(t -> t.contains("Cần đặt lại lịch tập"));
    }

    @Test
    void changingOnlyTheVeterinarianCancelsNothing() {
        TrainingSessionResponse a = book(plan, THURSDAY, ShiftType.MORNING, trainer);
        User newVet = user("vet2@flow2.test", RoleCode.VETERINARIAN);
        staffService.change(horse.getId(), null, newVet.getId(), manager);
        assertThat(sessions.findById(a.id()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(held(THURSDAY, ShiftType.MORNING)).isTrue();
    }

    // ---- flow2-backend-fixes: một Groom không bị giao hai buổi trùng ngày và ca (training-groom-booking) --------

    private SaveTrainingSessionRequest reqWithGroom(LocalDate date, ShiftType shift, User g) {
        return new SaveTrainingSessionRequest(date, shift, 1200, null, Surface.TURF, SessionIntensity.LIGHT, g == null ? null : g.getId());
    }

    private TrainingSessionResponse bookWithGroom(TrainingPlan p, LocalDate date, ShiftType shift, User g) {
        return sessionService.create(p.getId(), reqWithGroom(date, shift, g), auth(trainer));
    }

    private long sessionCount() {
        return sessions.count();
    }

    /** Buổi lưu thẳng (bỏ qua luật tạo) với trạng thái và Groom cho trước, ở ca sáng. */
    private TrainingSession stored(TrainingPlan p, LocalDate date, ShiftType shift, User g, SessionStatus status) {
        TrainingSession s = session(p, date, shift.start(), 1200, SessionIntensity.LIGHT, status);
        s.setShift(shift);
        s.setEndTime(shift.end());
        s.setGroom(g);
        return sessions.save(s);
    }

    @Test
    void createWithABusyGroomInTheSameShiftIs409AndNothingIsSaved() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        long before = sessionCount();
        assertRejected(() -> bookWithGroom(p2, THURSDAY, ShiftType.MORNING, groom), HttpStatus.CONFLICT, "GROOM_ALREADY_BOOKED", "");
        assertThat(sessionCount()).isEqualTo(before);
    }

    @Test
    void sameGroomInADifferentShiftOrOnADifferentDayIsFine() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        assertThat(bookWithGroom(p2, THURSDAY, ShiftType.AFTERNOON, groom).groomId()).isEqualTo(groom.getId());
        assertThat(bookWithGroom(p2, FRIDAY, ShiftType.MORNING, groom).groomId()).isEqualTo(groom.getId());
    }

    @Test
    void anotherGroomInTheSameShiftIsFine() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        assertThat(bookWithGroom(p2, THURSDAY, ShiftType.MORNING, otherGroom).groomId()).isEqualTo(otherGroom.getId());
    }

    @Test
    void editingWithoutMovingDoesNotConflictWithItself() {
        TrainingSessionResponse s = bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        TrainingSessionResponse edited = sessionService.update(s.id(), new SaveTrainingSessionRequest(THURSDAY, ShiftType.MORNING,
                1500, null, Surface.TURF, SessionIntensity.LIGHT, groom.getId()), auth(trainer));
        assertThat(edited.distanceM()).isEqualTo(1500);
        assertThat(edited.groomId()).isEqualTo(groom.getId());
    }

    @Test
    void movingOrEditingIntoAShiftWhereTheGroomIsBusyIs409() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        TrainingSessionResponse other = bookWithGroom(p2, THURSDAY, ShiftType.AFTERNOON, groom);
        // dời sang ca đã có buổi của Groom
        assertRejected(() -> sessionService.update(other.id(), reqWithGroom(THURSDAY, ShiftType.MORNING, groom), auth(trainer)),
                HttpStatus.CONFLICT, "GROOM_ALREADY_BOOKED", "");
        // đổi Groom trong lúc sửa sang người đang bận ca đó
        TrainingSessionResponse free = bookWithGroom(p2, FRIDAY, ShiftType.MORNING, otherGroom);
        bookWithGroom(plan, FRIDAY, ShiftType.MORNING, groom);
        assertRejected(() -> sessionService.update(free.id(), reqWithGroom(FRIDAY, ShiftType.MORNING, groom), auth(trainer)),
                HttpStatus.CONFLICT, "GROOM_ALREADY_BOOKED", "");
        assertThat(sessions.findById(free.id()).orElseThrow().getGroom().getId()).isEqualTo(otherGroom.getId());
    }

    @Test
    void canceledAndMissedSessionsDoNotBlockTheGroom() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        TrainingSessionResponse first = bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        sessionService.cancel(first.id(), "Mưa", auth(trainer));
        assertThat(bookWithGroom(p2, THURSDAY, ShiftType.MORNING, groom).status()).isEqualTo(SessionStatus.PLANNED);

        stored(plan, FRIDAY, ShiftType.AFTERNOON, groom, SessionStatus.MISSED);
        assertThat(bookWithGroom(p2, FRIDAY, ShiftType.AFTERNOON, groom).status()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void aBlockedSessionStillBlocksTheGroom() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        stored(plan, THURSDAY, ShiftType.MORNING, groom, SessionStatus.BLOCKED);
        assertRejected(() -> bookWithGroom(p2, THURSDAY, ShiftType.MORNING, groom), HttpStatus.CONFLICT, "GROOM_ALREADY_BOOKED", "");
    }

    @Test
    void changingToABusyGroomIs409AndKeepsThePreviousGroom() {
        TrainingPlan p2 = extraHorse("HF2002", trainer);
        bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        TrainingSessionResponse mine = bookWithGroom(p2, THURSDAY, ShiftType.MORNING, otherGroom);
        assertRejected(() -> sessionService.assignGroom(mine.id(), groom.getId(), auth(trainer)),
                HttpStatus.CONFLICT, "GROOM_ALREADY_BOOKED", "");
        assertThat(sessions.findById(mine.id()).orElseThrow().getGroom().getId()).isEqualTo(otherGroom.getId());
    }

    @Test
    void changingToAFreeGroomOrKeepingTheSameGroomWorks() {
        TrainingSessionResponse mine = bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        assertThat(sessionService.assignGroom(mine.id(), groom.getId(), auth(trainer)).groomId()).isEqualTo(groom.getId());
        assertThat(sessionService.assignGroom(mine.id(), otherGroom.getId(), auth(trainer)).groomId()).isEqualTo(otherGroom.getId());
    }

    @Test
    void groomHasSessionSeesActiveSessionsAndHonoursTheExcludedOne() {
        TrainingSessionResponse a = bookWithGroom(plan, THURSDAY, ShiftType.MORNING, groom);
        assertThat(shiftService.groomHasSession(groom.getId(), THURSDAY, ShiftType.MORNING, null)).isTrue();
        assertThat(shiftService.groomHasSession(groom.getId(), THURSDAY, ShiftType.MORNING, a.id())).isFalse();
        assertThat(shiftService.groomHasSession(groom.getId(), THURSDAY, ShiftType.AFTERNOON, null)).isFalse();
        assertThat(shiftService.groomHasSession(otherGroom.getId(), THURSDAY, ShiftType.MORNING, null)).isFalse();
        sessionService.cancel(a.id(), "Mưa", auth(trainer));
        assertThat(shiftService.groomHasSession(groom.getId(), THURSDAY, ShiftType.MORNING, null)).isFalse();
    }
}
