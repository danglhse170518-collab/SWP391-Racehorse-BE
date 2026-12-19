package com.rtms.service;

import com.rtms.dto.response.SessionCancelRequestResponse;
import com.rtms.entity.SessionCancelRequest;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.enums.*;
import com.rtms.exception.ApiException;
import com.rtms.repository.SessionCancelRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Groom báo ngựa có vấn đề và xin huỷ buổi chưa bắt đầu; Head Trainer phụ trách duyệt hoặc từ chối. Đồng hồ test: 10:00 hôm nay. */
class SessionCancelRequestTest extends TrainingTestBase {

    @Autowired SessionCancelRequestService service;
    @Autowired SessionCancelRequestRepository requests;
    @Autowired TrainingSessionService sessionService;

    private TrainingPlan plan;

    @BeforeEach
    void plan() {
        plan = plan(horse, TrainingPhase.BASE, TODAY.minusDays(1), TODAY.plusDays(40));
    }

    private TrainingSession stored(java.time.LocalDate date, ShiftType shift) {
        TrainingSession s = session(plan, date, shift.start(), 1200, SessionIntensity.LIGHT, SessionStatus.PLANNED);
        s.setShift(shift);
        s.setEndTime(shift.end());
        s.setGroom(groom);
        return sessions.save(s);
    }

    /** Ca chiều hôm nay: lúc 10:00 chưa bắt đầu. */
    private TrainingSession todayAfternoon() {
        return stored(TODAY, ShiftType.AFTERNOON);
    }

    private static void assertCode(Runnable call, HttpStatus status, String code) {
        assertThatThrownBy(call::run).satisfies(e -> {
            assertThat(((ApiException) e).getStatus()).isEqualTo(status);
            if (code != null) assertThat(((ApiException) e).getCode()).isEqualTo(code);
        });
    }

    @Test
    void groomRequestsAndTheTrainerVetAndManagerAreTold() {
        TrainingSession s = stored(THURSDAY, ShiftType.MORNING);

        SessionCancelRequestResponse r = service.create(s.getId(), "  Ngựa đi khập khiễng ", auth(groom));

        assertThat(r.status()).isEqualTo(CancelRequestStatus.PENDING);
        assertThat(r.reason()).isEqualTo("Ngựa đi khập khiễng");
        assertThat(r.groomId()).isEqualTo(groom.getId());
        assertThat(titlesOf(trainer)).contains("Groom xin huỷ buổi tập");
        assertThat(titlesOf(vet)).contains("Groom báo ngựa có vấn đề");
        assertThat(titlesOf(manager)).contains("Groom xin huỷ buổi tập");
    }

    @Test
    void onlyTheAssignedGroomCanRequest() {
        TrainingSession s = stored(THURSDAY, ShiftType.MORNING);
        assertCode(() -> service.create(s.getId(), "x", auth(otherGroom)), HttpStatus.FORBIDDEN, null);
        assertCode(() -> service.create(s.getId(), "x", auth(trainer)), HttpStatus.FORBIDDEN, null);
        assertCode(() -> service.create(99999L, "x", auth(groom)), HttpStatus.NOT_FOUND, null);
    }

    @Test
    void secondPendingRequestForTheSameSessionIs409() {
        TrainingSession s = stored(THURSDAY, ShiftType.MORNING);
        service.create(s.getId(), "Ngựa mệt", auth(groom));
        assertCode(() -> service.create(s.getId(), "Lại gửi", auth(groom)), HttpStatus.CONFLICT, "CANCEL_REQUEST_EXISTS");
    }

    @Test
    void aSessionWhoseShiftHasStartedCannotBeRequested() {
        TrainingSession morning = stored(TODAY, ShiftType.MORNING); // 08:00 đã qua lúc 10:00
        assertCode(() -> service.create(morning.getId(), "x", auth(groom)), HttpStatus.CONFLICT, "SESSION_STARTED");
        TrainingSession canceled = stored(THURSDAY, ShiftType.AFTERNOON);
        canceled.setStatus(SessionStatus.CANCELED);
        sessions.save(canceled);
        assertCode(() -> service.create(canceled.getId(), "x", auth(groom)), HttpStatus.CONFLICT, "SESSION_NOT_CANCELABLE");
    }

    @Test
    void approvingCancelsTheSessionEvenOnTheTrainingDayAndTellsTheGroom() {
        TrainingSession s = todayAfternoon();
        var r = service.create(s.getId(), "Ngựa sốt nhẹ", auth(groom));

        var done = service.approve(r.id(), "Đã rõ", auth(trainer));

        assertThat(done.status()).isEqualTo(CancelRequestStatus.APPROVED);
        assertThat(done.handledByName()).isEqualTo(trainer.getFullName());
        TrainingSession stored = sessions.findById(s.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(SessionStatus.CANCELED);
        assertThat(stored.getCancelReason()).contains("Ngựa sốt nhẹ");
        assertThat(titlesOf(groom)).contains("Yêu cầu huỷ buổi tập đã được duyệt");
    }

    @Test
    void onlyTheResponsibleTrainerCanHandle() {
        TrainingSession s = stored(THURSDAY, ShiftType.MORNING);
        var r = service.create(s.getId(), "Ngựa mệt", auth(groom));
        assertCode(() -> service.approve(r.id(), null, auth(otherTrainer)), HttpStatus.FORBIDDEN, null);
        assertCode(() -> service.reject(r.id(), "Không", auth(otherTrainer)), HttpStatus.FORBIDDEN, null);
        assertCode(() -> service.approve(r.id(), null, auth(manager)), HttpStatus.FORBIDDEN, null);
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
    }

    @Test
    void rejectingNeedsANoteKeepsTheSessionAndCannotBeHandledTwice() {
        TrainingSession s = stored(THURSDAY, ShiftType.MORNING);
        var r = service.create(s.getId(), "Ngựa mệt", auth(groom));
        assertCode(() -> service.reject(r.id(), "  ", auth(trainer)), HttpStatus.BAD_REQUEST, null);

        var rejected = service.reject(r.id(), "Bác sĩ đã khám, ngựa ổn", auth(trainer));

        assertThat(rejected.status()).isEqualTo(CancelRequestStatus.REJECTED);
        assertThat(rejected.handleNote()).isEqualTo("Bác sĩ đã khám, ngựa ổn");
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.PLANNED);
        assertThat(titlesOf(groom)).contains("Yêu cầu huỷ buổi tập bị từ chối");
        assertCode(() -> service.approve(r.id(), null, auth(trainer)), HttpStatus.CONFLICT, "CANCEL_REQUEST_CLOSED");
        // Sau khi bị từ chối, Groom có thể gửi lại yêu cầu mới.
        assertThat(service.create(s.getId(), "Ngựa vẫn khập khiễng", auth(groom)).status()).isEqualTo(CancelRequestStatus.PENDING);
    }

    @Test
    void theRequestExpiresWhenTheTrainerCancelsOrTheSessionStarts() {
        TrainingSession a = stored(THURSDAY, ShiftType.MORNING);
        var ra = service.create(a.getId(), "Ngựa mệt", auth(groom));
        sessionService.cancel(a.getId(), "Mưa", auth(trainer));
        assertThat(statusOf(ra.id())).isEqualTo(CancelRequestStatus.EXPIRED);

        TrainingSession b = todayAfternoon();
        var rb = service.create(b.getId(), "Ngựa mệt", auth(groom));
        sessionService.start(b.getId(), auth(trainer));
        assertThat(statusOf(rb.id())).isEqualTo(CancelRequestStatus.EXPIRED);
        assertCode(() -> service.approve(rb.id(), null, auth(trainer)), HttpStatus.CONFLICT, "CANCEL_REQUEST_CLOSED");
    }

    @Test
    void theRequestExpiresWhenTheSessionIsMarkedMissed() {
        TrainingSession s = todayAfternoon();
        var r = service.create(s.getId(), "Ngựa mệt", auth(groom));
        sessionService.markMissed(TODAY);
        assertThat(sessions.findById(s.getId()).orElseThrow().getStatus()).isEqualTo(SessionStatus.MISSED);
        assertThat(statusOf(r.id())).isEqualTo(CancelRequestStatus.EXPIRED);
    }

    @Test
    void listIsScopedByRoleAndFilteredByStatus() {
        TrainingSession a = stored(THURSDAY, ShiftType.MORNING);
        TrainingSession b = stored(FRIDAY, ShiftType.MORNING);
        var ra = service.create(a.getId(), "Ngựa mệt", auth(groom));
        service.create(b.getId(), "Ngựa sốt", auth(groom));
        service.reject(ra.id(), "Ổn", auth(trainer));

        assertThat(service.list(null, auth(trainer))).hasSize(2);
        assertThat(service.list(CancelRequestStatus.PENDING, auth(trainer))).hasSize(1)
                .allSatisfy(r -> assertThat(r.sessionId()).isEqualTo(b.getId()));
        assertThat(service.list(CancelRequestStatus.REJECTED, auth(manager))).hasSize(1);
        assertThat(service.list(null, auth(groom))).hasSize(2);
        assertThat(service.list(null, auth(otherGroom))).isEmpty();
        assertThat(service.list(null, auth(otherTrainer))).isEmpty();
        assertCode(() -> service.list(null, auth(owner)), HttpStatus.FORBIDDEN, null);
    }

    @Autowired jakarta.persistence.EntityManager em;

    /** Đọc lại từ DB vì job và truy vấn hàng loạt đổi trạng thái mà không qua entity đang nạp. */
    private CancelRequestStatus statusOf(Long id) {
        em.flush();
        SessionCancelRequest r = requests.findById(id).orElseThrow();
        em.refresh(r);
        return r.getStatus();
    }
}
