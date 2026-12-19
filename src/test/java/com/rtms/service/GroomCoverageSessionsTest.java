package com.rtms.service;

import com.rtms.dto.request.AssignHorseGroomRequest;
import com.rtms.dto.request.CreateGroomCoverageRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.entity.GroomCoverage;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.repository.GroomCoverageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Groom của buổi tập tự theo người đang chăm ngựa: Manager bố trí trực thay hoặc đổi Groom chính thì các buổi chưa bắt đầu
 * được cập nhật và người liên quan được báo; khi trực thay kết thúc thì trả về Groom chính.
 */
class GroomCoverageSessionsTest extends TrainingTestBase {

    @Autowired GroomAssignmentService assignments;
    @Autowired GroomCoverageRepository coverages;
    @Autowired TrainingSessionService sessionService;

    private final LocalDate today = LocalDate.now();
    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, today.minusDays(1), today.plusDays(40));
    }

    private TrainingSession stored(LocalDate date, ShiftType shift, SessionStatus status) {
        TrainingSession s = session(plan, date, shift.start(), 1200, SessionIntensity.LIGHT, status);
        s.setShift(shift);
        s.setEndTime(shift.end());
        s.setGroom(groom);
        return sessions.save(s);
    }

    private Long groomOf(TrainingSession s) {
        return sessions.findById(s.getId()).orElseThrow().getGroom().getId();
    }

    @Test
    void coverageMovesTheNotStartedSessionsOfThePeriodAndNotifiesBothGrooms() {
        TrainingSession planned = stored(today.plusDays(1), ShiftType.MORNING, SessionStatus.PLANNED);
        TrainingSession blocked = stored(today.plusDays(2), ShiftType.AFTERNOON, SessionStatus.BLOCKED);
        TrainingSession afterPeriod = stored(today.plusDays(5), ShiftType.MORNING, SessionStatus.PLANNED);
        TrainingSession canceled = stored(today.plusDays(1), ShiftType.AFTERNOON, SessionStatus.CANCELED);
        TrainingSession done = stored(today.plusDays(1), ShiftType.MORNING, SessionStatus.DONE);

        assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(), CoverageMode.UNTIL_DATE,
                today.plusDays(2), "Groom chính bận"), auth(manager));

        assertThat(groomOf(planned)).isEqualTo(otherGroom.getId());
        assertThat(groomOf(blocked)).isEqualTo(otherGroom.getId());
        assertThat(groomOf(afterPeriod)).isEqualTo(groom.getId());
        assertThat(groomOf(canceled)).isEqualTo(groom.getId());
        assertThat(groomOf(done)).isEqualTo(groom.getId());
        assertThat(titlesOf(otherGroom)).contains("Bạn được giao buổi tập của ngựa " + horse.getName());
        assertThat(titlesOf(groom)).contains("Buổi tập đã giao cho Groom khác");
    }

    @Test
    void endingTheCoverageGivesTheSessionsBackToThePrimaryGroom() {
        TrainingSession s = stored(today.plusDays(1), ShiftType.MORNING, SessionStatus.PLANNED);
        var c = assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(), CoverageMode.UNTIL_RETURN,
                null, "Groom chính nghỉ"), auth(manager));
        assertThat(groomOf(s)).isEqualTo(otherGroom.getId());

        assignments.end(c.id(), null, auth(manager));

        assertThat(groomOf(s)).isEqualTo(groom.getId());
    }

    @Test
    void aSessionAlreadyStartedIsLeftWithItsGroom() {
        TrainingSession running = stored(today.plusDays(1), ShiftType.MORNING, SessionStatus.IN_PROGRESS);

        assignments.cover(new CreateGroomCoverageRequest(horse.getId(), otherGroom.getId(), CoverageMode.UNTIL_RETURN,
                null, "Groom chính nghỉ"), auth(manager));

        assertThat(groomOf(running)).isEqualTo(groom.getId());
    }

    @Test
    void changingThePrimaryGroomMovesTheFutureSessions() {
        TrainingSession s = stored(today.plusDays(3), ShiftType.AFTERNOON, SessionStatus.PLANNED);

        assignments.assignPrimary(horse.getId(), new AssignHorseGroomRequest(otherGroom.getId()), auth(manager));

        assertThat(groomOf(s)).isEqualTo(otherGroom.getId());
        assertThat(titlesOf(otherGroom)).contains("Bạn được giao buổi tập của ngựa " + horse.getName());
    }

    @Test
    void newSessionsOfACoveredDayGoToTheSubstitute() {
        coverages.save(GroomCoverage.builder().horse(horse).primaryGroom(groom).substitute(otherGroom)
                .startDate(TODAY).endDate(null).mode(CoverageMode.UNTIL_RETURN).reason("Nghỉ").approvedBy(manager)
                .createdAt(java.time.LocalDateTime.now()).build());

        var created = sessionService.create(plan.getId(), new SaveTrainingSessionRequest(today.plusDays(1), ShiftType.MORNING, 1200,
                null, Surface.TURF, SessionIntensity.LIGHT, null), auth(trainer));

        assertThat(created.groomId()).isEqualTo(otherGroom.getId());
    }
}
