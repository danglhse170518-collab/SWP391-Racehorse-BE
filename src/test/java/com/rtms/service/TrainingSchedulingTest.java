package com.rtms.service;

import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 02: Club Manager xếp buổi, giờ kết thúc bắt buộc và chặn trùng lịch của ngựa / Head Trainer. */
class TrainingSchedulingTest extends TrainingTestBase {

    @Autowired TrainingSessionService sessionService;

    private final LocalDate day = LocalDate.now().plusDays(2);
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(60));
    }

    private SaveTrainingSessionRequest req(String start, String end) {
        return new SaveTrainingSessionRequest(day, LocalTime.parse(start), LocalTime.parse(end), 1200, null, Surface.TURF,
                SessionIntensity.LIGHT, null);
    }

    private TrainingSessionResponse add(TrainingPlan p, String start, String end) {
        return sessionService.create(p.getId(), req(start, end), auth(trainer));
    }

    private void assertRejected(Runnable call, HttpStatus status, String message) {
        assertThatThrownBy(call::run).satisfies(e -> assertThat(statusOf(e)).isEqualTo(status)).hasMessageContaining(message);
    }

    // ---- Club Manager --------------------------------------------------------------------------------

    @Test
    void managerCreatesAndUpdatesSessionsOfAnyHorse() {
        TrainingSessionResponse created = sessionService.create(plan.getId(), req("06:00", "07:00"), auth(manager));
        assertThat(created.status()).isEqualTo(SessionStatus.PLANNED);
        assertThat(created.endTime()).isEqualTo(LocalTime.of(7, 0));

        TrainingSessionResponse updated = sessionService.update(created.id(), req("08:00", "09:00"), auth(manager));
        assertThat(updated.startTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(updated.endTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(horses.findById(horse.getId()).orElseThrow().getTrainer()).isEqualTo(trainer);
    }

    @Test
    void managerCannotCancelOrEvaluate() {
        TrainingSessionResponse created = add(plan, "06:00", "07:00");
        assertRejected(() -> sessionService.cancel(created.id(), "Mưa", auth(manager)), HttpStatus.FORBIDDEN, "phụ trách");
        TrainingSession done = session(plan, LocalDate.now(), LocalTime.of(5, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);
        done.setCompletedAt(hoursAgo(2));
        assertRejected(() -> sessionService.evaluate(done.getId(), new EvaluateSessionRequest(4, null, null), auth(manager)),
                HttpStatus.FORBIDDEN, "phụ trách");
    }

    @Test
    void horseWithoutTrainerCannotBeScheduledEvenByManager() {
        horse.setTrainer(null);
        horses.save(horse);
        assertRejected(() -> sessionService.create(plan.getId(), req("06:00", "07:00"), auth(manager)),
                HttpStatus.BAD_REQUEST, "chưa có Head Trainer");
    }

    @Test
    void horseNoLongerInTheClubCannotBeScheduled() {
        horse.setLifeStatus(LifeStatus.RETIRED);
        horses.save(horse);
        assertRejected(() -> sessionService.create(plan.getId(), req("06:00", "07:00"), auth(manager)),
                HttpStatus.BAD_REQUEST, "không còn ở trung tâm");
    }

    // ---- giờ kết thúc ----------------------------------------------------------------------------------

    @Test
    void endTimeMustBeAfterStartTime() {
        assertRejected(() -> add(plan, "07:00", "07:00"), HttpStatus.BAD_REQUEST, "sau giờ bắt đầu");
        assertRejected(() -> add(plan, "07:00", "06:00"), HttpStatus.BAD_REQUEST, "sau giờ bắt đầu");
    }

    // ---- trùng lịch ------------------------------------------------------------------------------------

    @Test
    void overlappingSessionOfTheSameHorseIs409() {
        add(plan, "06:00", "07:00");
        assertRejected(() -> add(plan, "06:30", "07:30"), HttpStatus.CONFLICT, "Trùng lịch");
        assertRejected(() -> add(plan, "05:00", "06:01"), HttpStatus.CONFLICT, "06:00");
        assertRejected(() -> add(plan, "06:10", "06:20"), HttpStatus.CONFLICT, "Trùng lịch");
    }

    @Test
    void overlappingSessionOfTheSameTrainerOnAnotherHorseIs409() {
        Horse second = horse("HF2090", "Cánh Gió", 5, HealthStatus.ELIGIBLE);
        TrainingPlan p2 = plan(second, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(60));
        add(plan, "06:00", "07:00");
        assertRejected(() -> add(p2, "06:30", "07:30"), HttpStatus.CONFLICT, "Head Trainer");
    }

    @Test
    void anotherTrainersHorseDoesNotConflict() {
        Horse second = horse("HF2091", "Gió Núi", 5, HealthStatus.ELIGIBLE);
        second.setTrainer(otherTrainer);
        horses.save(second);
        TrainingPlan p2 = plan(second, TrainingPhase.BASE, LocalDate.now(), LocalDate.now().plusDays(60));
        add(plan, "06:00", "07:00");
        assertThat(sessionService.create(p2.getId(), req("06:30", "07:30"), auth(otherTrainer)).status())
                .isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void touchingEdgesIsNotAnOverlap() {
        add(plan, "06:00", "07:00");
        add(plan, "07:00", "08:00");
    }

    @Test
    void editingASessionDoesNotConflictWithItselfButDoesWithOthers() {
        TrainingSessionResponse a = add(plan, "06:00", "07:00");
        add(plan, "09:00", "10:00");
        assertThat(sessionService.update(a.id(), req("06:15", "07:15"), auth(trainer)).endTime()).isEqualTo(LocalTime.of(7, 15));
        assertRejected(() -> sessionService.update(a.id(), req("09:30", "10:30"), auth(trainer)), HttpStatus.CONFLICT, "Trùng lịch");
    }

    @Test
    void canceledAndMissedSessionsAreIgnored() {
        TrainingSession canceled = session(plan, day, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.CANCELED);
        canceled.setEndTime(LocalTime.of(7, 0));
        TrainingSession missed = session(plan, day, LocalTime.of(8, 0), 1000, SessionIntensity.LIGHT, SessionStatus.MISSED);
        missed.setEndTime(LocalTime.of(9, 0));
        sessions.saveAll(java.util.List.of(canceled, missed));
        add(plan, "06:00", "07:00");
        add(plan, "08:00", "09:00");
    }

    @Test
    void oldSessionWithoutEndTimeDoesNotTakePartInTheCheck() {
        session(plan, day, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        assertThat(add(plan, "06:00", "07:00").status()).isEqualTo(SessionStatus.PLANNED);
    }
}
