package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.GroomOptionResponse;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.SessionVideo;
import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.VetShift;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.SessionIntensity;

import jakarta.persistence.LockModeType;
import com.rtms.exception.ApiException;
import com.rtms.response.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.VetShiftRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Flow 02: buổi tập trong giáo án - xếp lịch, giao Groom, bảng lịch ngày, hoàn thành, đánh giá (BR-12, BR-15, BR-18). */
@Service
@RequiredArgsConstructor
public class TrainingSessionService {

    /** Hạn Head Trainer ghi đánh giá kể từ lúc buổi tập xong (BR-18). */
    static final Duration EVALUATION_WINDOW = Duration.ofHours(48);
    static final int MAX_PAGE_SIZE = 50;
    private static final String LINK_VET_SESSION = "/vet/training-sessions/";
    private static final String LINK_SCHEDULE = "/training/schedule";
    private static final String LINK_OWNER_SESSION = "/owner/training-sessions/";
    private static final String LINK_PENDING_VITALS = "/training/pending-vitals";
    private static final java.util.regex.Pattern VIDEO_URL = java.util.regex.Pattern.compile("^https?://\\S+$", java.util.regex.Pattern.CASE_INSENSITIVE);

    private final TrainingPlanService planService;
    private final TrainingLockService lockService;
    private final TrainingSessionRepository sessions;
    private final UserRepository users;
    private final TrainingSettings settings;
    private final NotificationService notificationService;
    private final TrainingNotifier notifier;
    private final LoadAdjustmentService loadAdjustment;
    private final TrainingSessionPresenter presenter;
    private final VetShiftRepository vetShifts;
    private final HorseRepository horses;
    private final jakarta.persistence.EntityManager entityManager;

    // ---- xếp lịch ------------------------------------------------------------------------------------

    @Transactional
    public TrainingSessionResponse create(Long planId, SaveTrainingSessionRequest request, AuthUser user) {
        TrainingPlan plan = planService.findForUpdate(planId);
        Horse horse = plan.getHorse();
        entityManager.flush();
        entityManager.refresh(horse, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        requireCanSchedule(horse, user);
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw ApiException.badRequest("Giáo án đã đóng, không thể thêm buổi tập.");
        }
        User groom = request.groomId() == null ? null : activeGroom(request.groomId());

        requireEndAfterStart(request);
        List<String> warnings = checkRules(plan, horse, request, null);
        checkNoOverlap(horse, request, null);
        TrainingSession session = sessions.save(TrainingSession.builder().plan(plan).sessionDate(request.sessionDate())
                .startTime(request.startTime()).endTime(request.endTime()).distanceM(request.distanceM()).volume(blankToNull(request.volume()))
                .surface(request.surface()).intensity(request.intensity()).groom(groom).status(SessionStatus.PLANNED).build());
        if (groom != null) notifyGroom(groom, session, "Bạn được giao chuẩn bị ngựa cho buổi tập");
        return presenter.one(session, user, warnings);
    }

    /** Dời hoặc sửa một buổi còn ở trạng thái Đã lên lịch; áp dụng lại đúng các giới hạn như khi tạo. */
    @Transactional
    public TrainingSessionResponse update(Long id, SaveTrainingSessionRequest request, AuthUser user) {
        TrainingSession session = find(id);
        TrainingPlan plan = planService.findForUpdate(session.getPlan().getId());
        Horse horse = plan.getHorse();
        entityManager.flush();
        entityManager.refresh(horse, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        requireCanSchedule(horse, user);
        entityManager.refresh(session);
        requirePlanned(session, "Chỉ sửa được buổi Đã lên lịch.");
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw ApiException.badRequest("Giáo án đã đóng, không thể sửa buổi tập.");
        }
        User groom = request.groomId() == null ? null : activeGroom(request.groomId());

        requireEndAfterStart(request);
        List<String> warnings = checkRules(plan, horse, request, session.getId());
        checkNoOverlap(horse, request, session.getId());
        User oldGroom = session.getGroom();
        session.setSessionDate(request.sessionDate());
        session.setStartTime(request.startTime());
        session.setEndTime(request.endTime());
        session.setDistanceM(request.distanceM());
        session.setVolume(blankToNull(request.volume()));
        session.setSurface(request.surface());
        session.setIntensity(request.intensity());
        session.setGroom(groom);
        notifyGroomChange(oldGroom, groom, session);
        return presenter.one(session, user, warnings);
    }

    @Transactional
    public TrainingSessionResponse cancel(Long id, String reason, AuthUser user) {
        TrainingSession session = findAndLockHorse(id);
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
        boolean stoppedForLock = session.getStatus() == SessionStatus.IN_PROGRESS
                && lockService.isLocked(session.getPlan().getHorse());
        if (session.getStatus() != SessionStatus.BLOCKED && !stoppedForLock) {
            requirePlanned(session, "Chỉ huỷ buổi Đã lên lịch, Tạm chặn hoặc buổi đang tập khi ngựa bị khoá.");
        }
        session.setStatus(SessionStatus.CANCELED);
        session.setCancelReason(reason.trim());
        if (session.getGroom() != null) {
            notifyGroom(session.getGroom(), session, "Buổi tập đã bị huỷ");
        }
        return presenter.one(session, user);
    }

    @Transactional
    public TrainingSessionResponse assignGroom(Long id, Long groomId, AuthUser user) {
        TrainingSession session = findAndLockHorse(id);
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
        requirePlanned(session, "Chỉ giao Groom cho buổi tập đang ở trạng thái Đã lên lịch.");
        User groom = activeGroom(groomId);
        User old = session.getGroom();
        session.setGroom(groom);
        notifyGroomChange(old, groom, session);
        return presenter.one(session, user);
    }

    // ---- đọc -----------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public TrainingSessionResponse get(Long id, AuthUser user) {
        TrainingSession session = find(id);
        TrainingAccess.checkCanView(session.getPlan().getHorse(), user);
        return presenter.one(session, user);
    }

    /** Bảng lịch tập một ngày theo giờ; Groom chỉ thấy buổi của ngựa trong ô chuồng mình chăm. */
    @Transactional(readOnly = true)
    public List<TrainingSessionResponse> board(LocalDate date, AuthUser user) {
        LocalDate day = date == null ? LocalDate.now() : date;
        return presenter.many(sessions.findBoard(day).stream()
                .filter(s -> user.role() != RoleCode.GROOM || caresFor(s.getPlan().getHorse(), user))
                .sorted(Comparator.comparing(TrainingSession::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(TrainingSession::getId))
                .toList(), user);
    }

    /**
     * Lịch và kết quả buổi tập của một ngựa cho chủ ngựa: buổi sắp tới, đã tập, đã huỷ; mới nhất trước.
     * Chủ ngựa khác nhận 403; kết quả chỉ hiện khi buổi đã được đánh giá (che trong {@link TrainingSessionPresenter}).
     */
    @Transactional(readOnly = true)
    public PageResponse<TrainingSessionResponse> listForOwner(Long horseId, int page, int size, AuthUser user) {
        Horse horse = horses.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        CareAccess.checkCanViewHorse(horse, user);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        Page<TrainingSession> result = sessions.findOfHorsePaged(horseId, pageable);
        List<TrainingSessionResponse> items = presenter.many(result.getContent(), user);
        return new PageResponse<>(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    /** Danh sách Groom đang hoạt động để Head Trainer chọn khi giao việc, xếp theo tên. */
    @Transactional(readOnly = true)
    public List<GroomOptionResponse> listGrooms() {
        return users.findByRole_CodeAndActiveTrue(RoleCode.GROOM).stream()
                .sorted(Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER).thenComparing(User::getId))
                .map(GroomOptionResponse::from).toList();
    }

    // ---- hoàn thành và đánh giá ---------------------------------------------------------------------

    @Transactional
    public TrainingSessionResponse start(Long id, AuthUser user) {
        TrainingSession session = findForExecution(id, user);
        requirePlanned(session, "Chỉ bắt đầu được buổi tập đang ở trạng thái Đã lên lịch.");
        if (!session.getSessionDate().equals(LocalDate.now())) {
            throw ApiException.badRequest("Chỉ bắt đầu buổi tập vào ngày đã lên lịch.");
        }
        Horse horse = session.getPlan().getHorse();
        TrainingRules.checkCondition(horse, session.getIntensity(), lockService.isLocked(horse),
                session.getSessionDate(), settings.minAgeHeavyYears());
        session.setStatus(SessionStatus.IN_PROGRESS);
        return presenter.one(session, user);
    }

    /** Head Trainer phụ trách hoặc Groom được giao đánh dấu Đã tập; không đánh dấu trước ngày tập. */
    @Transactional
    public TrainingSessionResponse complete(Long id, AuthUser user) {
        TrainingSession session = findForExecution(id, user);
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            requirePlanned(session, "Chỉ hoàn thành được buổi tập ở trạng thái Đã lên lịch hoặc Đang thực hiện.");
        }
        if (session.getSessionDate().isAfter(LocalDate.now())) {
            throw ApiException.badRequest("Chưa đến ngày tập (" + TrainingAccess.date(session.getSessionDate())
                    + "), chưa thể đánh dấu Đã tập.");
        }
        session.setStatus(SessionStatus.DONE);
        session.setCompletedAt(LocalDateTime.now());
        notifyVetToRecordVitals(session);
        return presenter.one(session, user);
    }

    private TrainingSession findForExecution(Long id, AuthUser user) {
        TrainingSession session = findAndLockHorse(id);
        Horse horse = session.getPlan().getHorse();
        boolean assignedGroom = user.role() == RoleCode.GROOM && session.getGroom() != null
                && session.getGroom().getId().equals(user.id());
        if (!assignedGroom) TrainingAccess.requireResponsibleTrainer(horse, user);
        if (session.getIntensity() != SessionIntensity.LIGHT && lockService.isLocked(horse)) {
            throw ApiException.conflict("Ngựa đang bị khoá huấn luyện.");
        }
        return session;
    }

    /** Buổi Vừa/Nặng xong: báo bác sĩ phụ trách ngựa nhập chỉ số trong 24 giờ (BR-16). Ngựa chưa có bác sĩ thì không có ai để báo. */
    private void notifyVetToRecordVitals(TrainingSession session) {
        if (!session.getIntensity().isDemanding()) return;
        Horse horse = session.getPlan().getHorse();
        if (horse.getVet() == null) return;
        notificationService.notify(horse.getVet(), "Cần nhập chỉ số sinh tồn cho " + horse.getName(),
                "Buổi tập " + session.getIntensity().label().toLowerCase() + " ngày "
                        + TrainingAccess.date(session.getSessionDate()) + " của " + horse.getName()
                        + " đã xong. Vui lòng nhập chỉ số trong 24 giờ, sau hạn này sẽ không nhập được nữa.",
                LINK_PENDING_VITALS);
    }

    @Transactional
    public TrainingSessionResponse evaluate(Long id, EvaluateSessionRequest request, AuthUser user) {
        TrainingSession session = find(id);
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
        if (session.getStatus() != SessionStatus.DONE) {
            throw ApiException.badRequest("Chỉ đánh giá được buổi tập đã tập xong.");
        }
        if (session.getEvaluatedAt() != null) {
            throw ApiException.badRequest("Buổi tập này đã được đánh giá.");
        }
        if (request.rating() == null || request.rating() < 1 || request.rating() > 5) {
            throw ApiException.badRequest("Điểm đánh giá từ 1 đến 5.");
        }
        if (request.videoUrls() != null && request.videoUrls().stream().filter(java.util.Objects::nonNull).map(String::trim)
                .filter(u -> !u.isEmpty()).anyMatch(u -> !VIDEO_URL.matcher(u).matches())) {
            throw ApiException.badRequest("Link video phải bắt đầu bằng http:// hoặc https://.");
        }
        LocalDateTime doneAt = session.getCompletedAt() != null ? session.getCompletedAt()
                : session.getSessionDate().plusDays(1).atStartOfDay();
        if (LocalDateTime.now().isAfter(doneAt.plus(EVALUATION_WINDOW))) {
            throw ApiException.badRequest("Đã quá 48 giờ kể từ khi buổi tập kết thúc, không thể ghi đánh giá nữa.");
        }

        session.setRating(request.rating());
        session.setTrainerComment(blankToNull(request.comment()));
        session.setEvaluatedAt(LocalDateTime.now());
        if (request.videoUrls() != null) {
            request.videoUrls().stream().map(String::trim).filter(u -> !u.isEmpty()).distinct()
                    .forEach(u -> session.getVideos().add(SessionVideo.builder().session(session).videoUrl(u).build()));
        }
        loadAdjustment.evaluate(session.getPlan().getHorse());
        notifyOwnerOfEvaluation(session);
        notifyVetsOfEvaluation(session);
        return presenter.one(session, user);
    }

    /** Báo chủ ngựa khi buổi tập được đánh giá; ngựa chưa có chủ thì không có ai để báo. */
    private void notifyOwnerOfEvaluation(TrainingSession session) {
        Horse horse = session.getPlan().getHorse();
        if (horse.getOwner() == null) return;
        notificationService.notify(horse.getOwner(), "Buổi tập của " + horse.getName() + " đã được đánh giá",
                "Buổi tập ngày " + TrainingAccess.date(session.getSessionDate()) + " của " + horse.getName()
                        + " được Head Trainer chấm " + session.getRating() + "/5.",
                LINK_OWNER_SESSION + session.getId());
    }

    /**
     * Báo bác sĩ xem lại đánh giá, mọi mức cường độ: bác sĩ phụ trách ngựa; chưa có thì bác sĩ trực ca của buổi; không ai trực
     * hoặc buổi chưa có giờ bắt đầu thì mọi bác sĩ đang hoạt động. Không kéo dài hạn 24 giờ nhập chỉ số.
     */
    private void notifyVetsOfEvaluation(TrainingSession session) {
        Horse horse = session.getPlan().getHorse();
        List<User> recipients;
        if (horse.getVet() != null) {
            recipients = List.of(horse.getVet());
        } else {
            recipients = session.getStartTime() == null ? List.of()
                    : vetShifts.findByShiftDateAndShiftTypeAndVet_ActiveTrue(session.getSessionDate(),
                            ShiftType.of(session.getStartTime())).stream().map(VetShift::getVet).distinct().toList();
            if (recipients.isEmpty()) recipients = users.findByRole_CodeAndActiveTrue(RoleCode.VETERINARIAN);
        }
        String body = "Head Trainer đã đánh giá buổi tập ngày " + TrainingAccess.date(session.getSessionDate()) + " của "
                + horse.getName() + " (" + session.getRating() + "/5). Vui lòng xem lại nhận xét và đối chiếu chỉ số sinh tồn. "
                + "Thông báo này không thay đổi hạn nhập chỉ số 24 giờ.";
        recipients.forEach(v -> notificationService.notify(v, "Buổi tập của " + horse.getName() + " vừa được đánh giá",
                body, LINK_VET_SESSION + session.getId()));
    }

    // ---- job: buổi bỏ lỡ -----------------------------------------------------------------------------

    /**
     * Đánh dấu Bỏ lỡ mọi buổi còn Đã lên lịch tính đến hết ngày {@code upTo} (23:59 mỗi ngày và khi khởi động để bù ngày cũ),
     * rồi nhắc Head Trainer lên lịch lại nếu ngựa bỏ lỡ liên tiếp đủ số buổi cấu hình (BR-60). Mỗi ngựa nhắc tối đa một lần mỗi ngày.
     *
     * @return số buổi vừa chuyển sang Bỏ lỡ
     */
    @Transactional
    public int markMissed(LocalDate upTo) {
        List<TrainingSession> open = sessions.findPlannedUpTo(upTo);
        java.util.Map<Long, Horse> affected = new java.util.LinkedHashMap<>();
        entityManager.flush();
        int marked = 0;
        for (TrainingSession s : open.stream()
                .sorted(Comparator.comparing(session -> session.getPlan().getHorse().getId())).toList()) {
            entityManager.refresh(s.getPlan().getHorse(), LockModeType.PESSIMISTIC_WRITE);
            entityManager.refresh(s);
            if (s.getStatus() != SessionStatus.PLANNED || s.getSessionDate().isAfter(upTo)) continue;
            s.setStatus(SessionStatus.MISSED);
            marked++;
            affected.put(s.getPlan().getHorse().getId(), s.getPlan().getHorse());
        }

        int inARow = settings.missedAlertCount();
        var closed = java.util.EnumSet.of(SessionStatus.DONE, SessionStatus.MISSED);
        for (Horse horse : affected.values()) {
            List<TrainingSession> last = sessions.findByPlan_Horse_IdAndStatusInOrderBySessionDateDescIdDesc(
                    horse.getId(), closed, org.springframework.data.domain.PageRequest.of(0, inARow));
            if (last.size() == inARow && last.stream().allMatch(s -> s.getStatus() == SessionStatus.MISSED)) {
                notifier.notifyOnce(horse.getTrainer(), "Ngựa " + horse.getName() + " bỏ lỡ buổi tập liên tiếp",
                        "Ngựa " + horse.getName() + " đã bỏ lỡ " + inARow + " buổi tập liên tiếp. Vui lòng lên lịch lại.",
                        LINK_SCHEDULE, LocalDate.now().atStartOfDay());
            }
        }
        return marked;
    }

    // ---- khoá huấn luyện (BR-14) ---------------------------------------------------------------------

    @Transactional
    public int cancelDemandingSessions(Long horseId, String reason) {
        return cancelForLock(sessions.findFutureDemanding(horseId, LocalDate.now()), reason);
    }

    @Transactional
    public int cancelDemandingSessionsOfLockedHorses() {
        List<Long> lockedIds = lockService.openLockedHorseIds();
        List<TrainingSession> affected = sessions.findFutureDemandingOfLocked(LocalDate.now(),
                lockedIds.isEmpty() ? List.of(-1L) : lockedIds);
        return cancelForLock(affected, "Ngựa bị khoá huấn luyện.");
    }

    @Transactional(readOnly = true)
    public List<Long> inProgressSessionIds(Long horseId) {
        return sessions.findByPlan_Horse_IdAndStatus(horseId, SessionStatus.IN_PROGRESS).stream()
                .map(TrainingSession::getId).sorted().toList();
    }

    private int cancelForLock(List<TrainingSession> affected, String reason) {
        entityManager.flush();
        java.util.Map<Long, List<TrainingSession>> byHorse = new java.util.LinkedHashMap<>();
        for (TrainingSession s : affected.stream()
                .sorted(Comparator.comparing(session -> session.getPlan().getHorse().getId())).toList()) {
            Horse horse = s.getPlan().getHorse();
            entityManager.refresh(horse, LockModeType.PESSIMISTIC_WRITE);
            entityManager.refresh(s);
            if ((s.getStatus() != SessionStatus.PLANNED && s.getStatus() != SessionStatus.BLOCKED)
                    || s.getIntensity() == SessionIntensity.LIGHT
                    || s.getSessionDate().isBefore(LocalDate.now()) || !lockService.isLocked(horse)) {
                continue;
            }
            s.setStatus(SessionStatus.CANCELED);
            s.setCancelReason(reason);
            byHorse.computeIfAbsent(horse.getId(), k -> new java.util.ArrayList<>()).add(s);
        }
        byHorse.values().forEach(list -> {
            Horse horse = list.get(0).getPlan().getHorse();
            if (horse.getTrainer() != null) {
                notificationService.notify(horse.getTrainer(), "Khoá huấn luyện: đã huỷ buổi tập của " + horse.getName(),
                        "Ngựa " + horse.getName() + " bị khoá huấn luyện nên " + list.size()
                                + " buổi tập Vừa/Nặng sắp tới đã bị huỷ. Lý do: " + reason, LINK_SCHEDULE);
            }
            list.forEach(s -> {
                if (s.getGroom() != null) notifyGroom(s.getGroom(), s, "Buổi tập đã bị huỷ");
            });
        });
        return byHorse.values().stream().mapToInt(List::size).sum();
    }

    // ---- hỗ trợ --------------------------------------------------------------------------------------

    private List<String> checkRules(TrainingPlan plan, Horse horse, SaveTrainingSessionRequest r, Long excludeId) {
        LocalDate weekStart = TrainingRules.weekStart(r.sessionDate());
        List<TrainingSession> horseSessions = sessions.findOfHorse(horse.getId(), weekStart.minusDays(7),
                weekStart.plusDays(8), TrainingRules.COUNTED);
        List<TrainingSession> planSessions = sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(plan.getId());
        var candidate = new TrainingRules.Candidate(plan, r.sessionDate(), r.startTime(), r.distanceM(), r.intensity(), excludeId);
        var limits = new TrainingRules.Limits(settings.maxWeeklyIncreasePct(), settings.minAgeHeavyYears());
        return TrainingRules.check(candidate, horse, lockService.isLocked(horse), horseSessions, planSessions, limits,
                LocalDate.now());
    }

    /** Head Trainer phụ trách hoặc Club Manager xếp/sửa buổi; ngựa phải còn ở CLB và đã có Head Trainer phụ trách. */
    private void requireCanSchedule(Horse horse, AuthUser user) {
        TrainingAccess.requireTrainerOrManager(horse, user);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.badRequest("Ngựa không còn ở trung tâm huấn luyện nên không thể xếp buổi tập.");
        }
        if (horse.getTrainer() == null) {
            throw ApiException.badRequest("Ngựa chưa có Head Trainer phụ trách, vui lòng phân công trước khi xếp buổi tập.");
        }
    }

    private static void requireEndAfterStart(SaveTrainingSessionRequest r) {
        if (!r.endTime().isAfter(r.startTime())) {
            throw ApiException.badRequest("Giờ kết thúc phải sau giờ bắt đầu.");
        }
    }

    /**
     * Chặn trùng lịch: cùng ngày, khoảng giờ giao nhau (chạm mép không tính) với buổi khác của cùng ngựa hoặc cùng Head Trainer
     * phụ trách. Bỏ qua buổi Huỷ/Bỏ lỡ, chính buổi đang sửa và buổi cũ chưa có giờ kết thúc.
     */
    private void checkNoOverlap(Horse horse, SaveTrainingSessionRequest r, Long excludeId) {
        var statuses = java.util.EnumSet.of(SessionStatus.PLANNED, SessionStatus.BLOCKED, SessionStatus.IN_PROGRESS,
                SessionStatus.DONE);
        for (TrainingSession other : sessions.findSameDayForConflict(r.sessionDate(), horse.getId(),
                horse.getTrainer().getId(), statuses)) {
            if (other.getId().equals(excludeId) || other.getStartTime() == null) continue;
            if (r.startTime().isBefore(other.getEndTime()) && r.endTime().isAfter(other.getStartTime())) {
                Horse otherHorse = other.getPlan().getHorse();
                String who = otherHorse.getId().equals(horse.getId()) ? "ngựa " + horse.getName()
                        : "Head Trainer phụ trách (ngựa " + otherHorse.getName() + ")";
                throw ApiException.conflict("Trùng lịch: " + who + " đã có buổi tập ngày "
                        + TrainingAccess.date(other.getSessionDate()) + " từ " + other.getStartTime() + " đến "
                        + other.getEndTime() + ".");
            }
        }
    }

    private User activeGroom(Long groomId) {
        User groom = users.findById(groomId).orElseThrow(() -> ApiException.notFound("Không tìm thấy Groom."));
        if (!groom.isActive() || groom.getRole().getCode() != RoleCode.GROOM) {
            throw ApiException.badRequest("Người được chọn không phải Groom đang hoạt động.");
        }
        return groom;
    }

    private void requirePlanned(TrainingSession session, String message) {
        if (session.getStatus() != SessionStatus.PLANNED) throw ApiException.badRequest(message);
    }

    private static boolean caresFor(Horse horse, AuthUser user) {
        var stall = horse.getStall();
        return stall != null && stall.getGroom() != null && stall.getGroom().getId().equals(user.id());
    }

    private void notifyGroomChange(User old, User now, TrainingSession session) {
        if (Objects.equals(old == null ? null : old.getId(), now == null ? null : now.getId())) return;
        if (now != null) notifyGroom(now, session, "Bạn được giao chuẩn bị ngựa cho buổi tập");
        if (old != null) notifyGroom(old, session, "Buổi tập đã giao cho Groom khác");
    }

    private void notifyGroom(User groom, TrainingSession s, String title) {
        notificationService.notify(groom, title, "Ngựa " + s.getPlan().getHorse().getName() + ", ngày "
                + TrainingAccess.date(s.getSessionDate()) + (s.getStartTime() == null ? "" : " lúc " + s.getStartTime())
                + ", " + s.getIntensity().label().toLowerCase() + ", " + s.getDistanceM() + " m.", LINK_SCHEDULE);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private TrainingSession findAndLockHorse(Long id) {
        TrainingSession session = find(id);
        entityManager.flush();
        entityManager.refresh(session.getPlan().getHorse(), LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(session);
        return session;
    }

    TrainingSession find(Long id) {
        return sessions.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy buổi tập."));
    }
}
