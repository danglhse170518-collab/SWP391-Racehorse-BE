package com.rtms.service;

import com.rtms.entity.GroomCoverage;
import com.rtms.entity.Horse;
import com.rtms.entity.SessionCancelRequest;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.repository.GroomCoverageRepository;
import com.rtms.repository.SessionCancelRequestRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Thứ tự danh sách giáo án, lịch ngày, lịch sử của chủ ngựa và yêu cầu huỷ (spec training-list-ordering). */
class TrainingListOrderingTest extends TrainingTestBase {

    @Autowired TrainingPlanService planService;
    @Autowired TrainingSessionService sessionService;
    @Autowired SessionCancelRequestService cancelService;
    @Autowired SessionCancelRequestRepository cancelRequests;
    @Autowired GroomCoverageRepository coverages;

    @Test
    void plansAreOrderedActiveNowThenFutureThenClosedBeforePaging() {
        Horse h2 = horse("HF3002", "Ngựa Hai", 5, HealthStatus.ELIGIBLE);
        Horse h3 = horse("HF3003", "Ngựa Ba", 5, HealthStatus.ELIGIBLE);
        Horse h4 = horse("HF3004", "Ngựa Bốn", 5, HealthStatus.ELIGIBLE);
        Horse h5 = horse("HF3005", "Ngựa Năm", 5, HealthStatus.ELIGIBLE);
        var closedOld = plan(horse, TrainingPhase.BASE, TODAY.minusDays(60), TODAY.minusDays(30));
        closedOld.setStatus(PlanStatus.CLOSED);
        plans.save(closedOld);
        var closedRecent = plan(h2, TrainingPhase.BASE, TODAY.minusDays(40), TODAY.minusDays(5));
        closedRecent.setStatus(PlanStatus.CLOSED);
        plans.save(closedRecent);
        var futureFar = plan(h3, TrainingPhase.BASE, TODAY.plusDays(30), TODAY.plusDays(60));
        var futureNear = plan(h4, TrainingPhase.BASE, TODAY.plusDays(7), TODAY.plusDays(30));
        var current = plan(h5, TrainingPhase.BASE, TODAY.minusDays(3), TODAY.plusDays(20));

        var page = planService.list(null, null, null, null, 0, 3, auth(manager));
        assertThat(page.items()).extracting(p -> p.id())
                .containsExactly(current.getId(), futureNear.getId(), futureFar.getId());
        var rest = planService.list(null, null, null, null, 1, 3, auth(manager));
        assertThat(rest.items()).extracting(p -> p.id()).containsExactly(closedRecent.getId(), closedOld.getId());
    }

    @Test
    void dayBoardOrdersByShiftThenVietnameseHorseNameThenId() {
        Horse binh = horse("HF3010", "Bình", 5, HealthStatus.ELIGIBLE);
        Horse an = horse("HF3011", "An", 5, HealthStatus.ELIGIBLE);
        Horse anh = horse("HF3012", "Ánh", 5, HealthStatus.ELIGIBLE);
        Horse chieu = horse("HF3013", "Âu", 5, HealthStatus.ELIGIBLE);
        LocalDate day = TODAY.plusDays(1);
        session(plan(binh, TrainingPhase.BASE, TODAY, TODAY.plusDays(30)), day, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan(an, TrainingPhase.BASE, TODAY, TODAY.plusDays(30)), day, LocalTime.of(6, 30), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan(anh, TrainingPhase.BASE, TODAY, TODAY.plusDays(30)), day, LocalTime.of(7, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(plan(chieu, TrainingPhase.BASE, TODAY, TODAY.plusDays(30)), day, LocalTime.of(14, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);

        assertThat(sessionService.board(day, auth(manager))).extracting(TrainingSessionResponse::horseName)
                .containsExactly("An", "Ánh", "Bình", "Âu");
    }

    @Test
    void groomSeesTheSessionsOfTheDayTheyCoverEvenAsSubstituteForTomorrowOnly() {
        LocalDate tomorrow = TODAY.plusDays(1);
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(30));
        session(p, TODAY, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        session(p, tomorrow, LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        coverages.save(GroomCoverage.builder().horse(horse).primaryGroom(groom).substitute(otherGroom)
                .startDate(tomorrow).endDate(tomorrow).mode(CoverageMode.DAY).reason("Trực thay ngày mai")
                .approvedBy(manager).createdAt(LocalDateTime.now()).build());

        assertThat(sessionService.board(TODAY, auth(otherGroom))).isEmpty();
        assertThat(sessionService.board(TODAY, auth(groom))).hasSize(1);
        assertThat(sessionService.board(tomorrow, auth(otherGroom))).hasSize(1);
        assertThat(sessionService.board(tomorrow, auth(groom))).isEmpty();
    }

    @Test
    void ownerHistoryIsNewestDateFirstThenAfternoonBeforeMorning() {
        var p = plan(horse, TrainingPhase.BASE, TODAY.minusDays(10), TODAY.plusDays(10));
        var morning = session(p, TODAY.minusDays(1), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);
        var afternoon = session(p, TODAY.minusDays(1), LocalTime.of(14, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);
        var older = session(p, TODAY.minusDays(3), LocalTime.of(14, 0), 1000, SessionIntensity.LIGHT, SessionStatus.DONE);

        var result = sessionService.listForOwner(horse.getId(), 0, 10, auth(owner));
        assertThat(result.items()).extracting(TrainingSessionResponse::id)
                .containsExactly(afternoon.getId(), morning.getId(), older.getId());
    }

    @Test
    void pendingCancelRequestsListNearestSessionFirstAndProcessedNewestFirst() {
        var p = plan(horse, TrainingPhase.BASE, TODAY, TODAY.plusDays(30));
        var far = session(p, TODAY.plusDays(5), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        var near = session(p, TODAY.plusDays(1), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        var doneOld = session(p, TODAY.plusDays(2), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        var doneNew = session(p, TODAY.plusDays(3), LocalTime.of(6, 0), 1000, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        var rFar = request(far, CancelRequestStatus.PENDING);
        var rNear = request(near, CancelRequestStatus.PENDING);
        var rOld = request(doneOld, CancelRequestStatus.REJECTED);
        var rNew = request(doneNew, CancelRequestStatus.REJECTED);

        assertThat(cancelService.list(null, auth(manager))).extracting(r -> r.id())
                .containsExactly(rNear.getId(), rFar.getId(), rNew.getId(), rOld.getId());
    }

    private SessionCancelRequest request(TrainingSession s, CancelRequestStatus status) {
        return cancelRequests.save(SessionCancelRequest.builder().session(s).groom(groom).reason("Ngựa mệt")
                .status(status).createdAt(LocalDateTime.now()).build());
    }
}
