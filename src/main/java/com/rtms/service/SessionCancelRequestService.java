package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.SessionCancelRequestResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.SessionCancelRequest;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.enums.CancelRequestStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.SessionCancelRequestRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Flow 02: Groom báo ngựa có vấn đề và xin huỷ buổi tập; Head Trainer phụ trách duyệt (huỷ buổi, kể cả đúng ngày tập
 * miễn là ca chưa bắt đầu) hoặc từ chối. Yêu cầu tự hết hiệu lực khi buổi đã bắt đầu, bị huỷ hoặc bỏ lỡ.
 */
@Service
@RequiredArgsConstructor
public class SessionCancelRequestService {

    private static final String LINK_REQUESTS = "/training/cancel-requests";
    private static final String LINK_SCHEDULE = "/training/schedule";

    private final SessionCancelRequestRepository requests;
    private final TrainingSessionRepository sessions;
    private final TrainingSessionService sessionService;
    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;
    private final jakarta.persistence.EntityManager entityManager;

    /** Groom đang phụ trách buổi gửi yêu cầu huỷ kèm lý do. */
    @Transactional
    public SessionCancelRequestResponse create(Long sessionId, String reason, AuthUser user) {
        TrainingSession session = sessions.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy buổi tập."));
        Horse horse = session.getPlan().getHorse();
        entityManager.flush();
        entityManager.refresh(horse, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(session);
        boolean assigned = session.getGroom() != null && session.getGroom().getId().equals(user.id());
        if (user.role() != RoleCode.GROOM || !assigned) {
            throw ApiException.forbidden("Chỉ Groom được giao buổi tập này mới gửi được yêu cầu huỷ.");
        }
        if (session.getStatus() != SessionStatus.PLANNED && session.getStatus() != SessionStatus.BLOCKED) {
            throw ApiException.conflict("SESSION_NOT_CANCELABLE", "Chỉ gửi yêu cầu cho buổi Đã lên lịch hoặc Tạm chặn.");
        }
        if (TrainingRules.hasStarted(session, LocalDateTime.now(clock))) {
            throw ApiException.conflict("SESSION_STARTED", "Ca của buổi tập đã bắt đầu, không thể gửi yêu cầu huỷ.");
        }
        if (requests.existsBySession_IdAndStatus(session.getId(), CancelRequestStatus.PENDING)) {
            throw ApiException.conflict("CANCEL_REQUEST_EXISTS", "Buổi tập này đã có yêu cầu huỷ đang chờ xử lý.");
        }
        User groom = users.getReferenceById(user.id());
        SessionCancelRequest r = requests.save(SessionCancelRequest.builder().session(session).groom(groom)
                .reason(reason.trim()).status(CancelRequestStatus.PENDING).createdAt(LocalDateTime.now(clock)).build());
        String what = "Groom " + groom.getFullName() + " báo ngựa " + horse.getName() + " có vấn đề và xin huỷ buổi tập ngày "
                + TrainingAccess.date(session.getSessionDate()) + (session.getStartTime() == null ? "" : " lúc " + session.getStartTime())
                + ". Lý do: " + r.getReason();
        if (horse.getTrainer() != null) notifications.notify(horse.getTrainer(), "Groom xin huỷ buổi tập", what, LINK_REQUESTS);
        if (horse.getVet() != null) notifications.notify(horse.getVet(), "Groom báo ngựa có vấn đề", what, LINK_SCHEDULE);
        notifications.notifyRole(RoleCode.CLUB_MANAGER, "Groom xin huỷ buổi tập", what, LINK_REQUESTS);
        return SessionCancelRequestResponse.from(r);
    }

    /** Head Trainer phụ trách duyệt: huỷ buổi, đóng yêu cầu và báo Groom. */
    @Transactional
    public SessionCancelRequestResponse approve(Long id, String note, AuthUser user) {
        SessionCancelRequest r = find(id);
        TrainingSession session = r.getSession();
        Horse horse = session.getPlan().getHorse();
        TrainingAccess.requireResponsibleTrainer(horse, user);
        entityManager.flush();
        entityManager.refresh(horse, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(session);
        entityManager.refresh(r);
        requirePending(r);
        User by = users.getReferenceById(user.id());
        String why = "Groom xin huỷ: " + r.getReason();
        sessionService.cancelForGroomRequest(session, why.length() > 500 ? why.substring(0, 500) : why, by);
        close(r, CancelRequestStatus.APPROVED, by, note);
        notifications.notify(r.getGroom(), "Yêu cầu huỷ buổi tập đã được duyệt", "Buổi tập ngày "
                + TrainingAccess.date(session.getSessionDate()) + " của ngựa " + horse.getName() + " đã được huỷ."
                + noteText(note), LINK_SCHEDULE);
        return SessionCancelRequestResponse.from(r);
    }

    /** Head Trainer phụ trách từ chối, bắt buộc có ghi chú; buổi giữ nguyên. */
    @Transactional
    public SessionCancelRequestResponse reject(Long id, String note, AuthUser user) {
        if (note == null || note.isBlank()) throw ApiException.badRequest("Vui lòng nhập lý do từ chối.");
        SessionCancelRequest r = find(id);
        Horse horse = r.getSession().getPlan().getHorse();
        TrainingAccess.requireResponsibleTrainer(horse, user);
        entityManager.flush();
        entityManager.refresh(r);
        requirePending(r);
        close(r, CancelRequestStatus.REJECTED, users.getReferenceById(user.id()), note);
        notifications.notify(r.getGroom(), "Yêu cầu huỷ buổi tập bị từ chối", "Buổi tập ngày "
                + TrainingAccess.date(r.getSession().getSessionDate()) + " của ngựa " + horse.getName()
                + " vẫn giữ nguyên." + noteText(note), LINK_SCHEDULE);
        return SessionCancelRequestResponse.from(r);
    }

    /** Head Trainer thấy yêu cầu của ngựa mình, Manager thấy tất cả, Groom thấy yêu cầu của mình. */
    @Transactional(readOnly = true)
    public List<SessionCancelRequestResponse> list(CancelRequestStatus status, AuthUser user) {
        List<SessionCancelRequest> found = switch (user.role()) {
            case GROOM -> requests.ofGroom(user.id(), status);
            case HEAD_TRAINER -> requests.ofTrainer(user.id(), status);
            case CLUB_MANAGER -> requests.ofTrainer(null, status);
            default -> throw ApiException.forbidden("Bạn không có quyền xem yêu cầu huỷ buổi tập.");
        };
        return found.stream().map(SessionCancelRequestResponse::from).toList();
    }

    private SessionCancelRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy yêu cầu huỷ buổi tập."));
    }

    private static void requirePending(SessionCancelRequest r) {
        if (r.getStatus() != CancelRequestStatus.PENDING) {
            throw ApiException.conflict("CANCEL_REQUEST_CLOSED", "Yêu cầu này đã được xử lý hoặc hết hiệu lực.");
        }
    }

    private void close(SessionCancelRequest r, CancelRequestStatus status, User by, String note) {
        r.setStatus(status);
        r.setHandledBy(by);
        r.setHandledAt(LocalDateTime.now(clock));
        r.setHandleNote(note == null || note.isBlank() ? null : note.trim());
    }

    private static String noteText(String note) {
        return note == null || note.isBlank() ? "" : " Ghi chú: " + note.trim();
    }
}
