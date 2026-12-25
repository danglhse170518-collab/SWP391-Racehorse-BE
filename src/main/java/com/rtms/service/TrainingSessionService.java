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
import com.rtms.entity.enums.HealthStatus;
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

import java.time.Clock;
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
    private final com.rtms.repository.PreventiveCareRepository preventiveCare;

    private boolean resting(Horse horse, LocalDate day) {
        return preventiveCare.existsByHorse_IdAndRestUntilGreaterThanEqualAndCompletedAtBefore(
                horse.getId(), day, day.plusDays(1).atStartOfDay());
    }

    private void checkVaccinationRest(Horse horse, LocalDate day) {
        if (resting(horse, day)) {
            throw ApiException.conflict("Ngựa đang nghỉ sau tiêm phòng. Vui lòng chọn ngày tập khác.");
        }
    }
    private final TrainingSessionRepository sessions;
    private final UserRepository users;
    private final TrainingSettings settings;
    private final PackageSettings packageSettings;
    private final NotificationService notificationService;
    private final TrainingNotifier notifier;
    private final LoadAdjustmentService loadAdjustment;
    private final TrainingSessionPresenter presenter;
    private final HorseRepository horses;
    private final TrainingShiftService shifts;
    private final RoutineExamPlanningService routineExams;
    private final Clock clock;
    private final VetShiftRepository vetShifts;
    private final com.rtms.repository.SessionCancelRequestRepository cancelRequests;
    private final jakarta.persistence.EntityManager entityManager;
    private final GroomAssignmentService groomAssignments;
    private final TrainingSimulationService simulations;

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
        List<TrainingRules.Warning> warnings = new java.util.ArrayList<>(checkRules(plan, horse, request, null));
        User groom = groomForDay(horse, request.sessionDate());
        requireHorseFreeInShift(horse, request, null);
        shifts.claim(request.sessionDate(), request.shift(), horse.getTrainer(), null);
        routineExamWarning(horse, request).ifPresent(warnings::add);
        var split = com.rtms.entity.enums.WorkoutType.split(request.workoutType(), request.volume());
        TrainingSession session = sessions.save(TrainingSession.builder().plan(plan).sessionDate(request.sessionDate())
                .shift(request.shift()).startTime(request.shift().start()).endTime(request.shift().end())
                .distanceM(request.distanceM()).volume(split.volume()).workoutType(split.type())
                .surface(request.surface()).intensity(request.intensity()).groom(groom).status(SessionStatus.PLANNED).build());
        if (groom != null) notifyGroom(groom, session, "Bạn được giao chuẩn bị ngựa cho buổi tập");
        return presenter.one(session, user, warnings.stream().map(TrainingRules.Warning::message).toList(),
                warnings.stream().map(TrainingRules.Warning::detail).toList());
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
        TrainingRules.requireEditable(session, now());
        if (plan.getStatus() != PlanStatus.ACTIVE) {
            throw ApiException.badRequest("Giáo án đã đóng, không thể sửa buổi tập.");
        }
        List<TrainingRules.Warning> warnings = new java.util.ArrayList<>(checkRules(plan, horse, request, session.getId()));
        User groom = groomForDay(horse, request.sessionDate());
        requireHorseFreeInShift(horse, request, session.getId());
        LocalDate oldDate = session.getSessionDate();
        ShiftType oldShift = TrainingShiftService.shiftOf(session);
        claimInOrder(oldDate, oldShift, request, horse.getTrainer(), session.getId());
        routineExamWarning(horse, request).ifPresent(warnings::add);
        User oldGroom = session.getGroom();
        session.setSessionDate(request.sessionDate());
        session.setShift(request.shift());
        session.setStartTime(request.shift().start());
        session.setEndTime(request.shift().end());
        session.setDistanceM(request.distanceM());
        var split = com.rtms.entity.enums.WorkoutType.split(request.workoutType(), request.volume());
        session.setVolume(split.volume());
        session.setWorkoutType(split.type());
        session.setSurface(request.surface());
        session.setIntensity(request.intensity());
        session.setGroom(groom);
        if (oldShift != null && (!oldDate.equals(request.sessionDate()) || oldShift != request.shift())) {
            shifts.releaseIfEmpty(oldDate, oldShift);
        }
        notifyGroomChange(oldGroom, groom, session);
        return presenter.one(session, user, warnings.stream().map(TrainingRules.Warning::message).toList(),
                warnings.stream().map(TrainingRules.Warning::detail).toList());
    }

    @Transactional
    public TrainingSessionResponse cancel(Long id, String reason, AuthUser user) {
        TrainingSession session = findAndLockHorse(id);
        Horse horse = session.getPlan().getHorse();
        TrainingAccess.requireResponsibleTrainer(horse, user);
        boolean healthException = lockService.isLocked(horse) || isUnfit(horse) || resting(horse, session.getSessionDate())
                || (horse.getHealthStatus() == HealthStatus.MONITORING && session.getIntensity().isDemanding());
        boolean stoppedForLock = session.getStatus() == SessionStatus.IN_PROGRESS && healthException;
        if (session.getStatus() != SessionStatus.BLOCKED && !stoppedForLock) {
            requirePlanned(session, "Chỉ huỷ buổi Đã lên lịch, Tạm chặn hoặc buổi đang tập khi ngựa bị khoá.");
        }
        if (!stoppedForLock && TrainingRules.hasStarted(session, now()) && !healthException) {
            throw ApiException.conflict("TRAINING_DAY_LOCKED", "Buổi tập đã khoá vì ca tập đã bắt đầu ("
                    + TrainingAccess.date(session.getSessionDate()) + "), chỉ huỷ được khi ngựa bị khoá huấn luyện, "
                    + "chấn thương hoặc cách ly.");
        }
        markCanceled(session, reason.trim(), users.getReferenceById(user.id()));
        shifts.releaseIfEmpty(session.getSessionDate(), TrainingShiftService.shiftOf(session));
        if (session.getGroom() != null) {
            notifyGroom(session.getGroom(), session, "Buổi tập đã bị huỷ");
        }
        return presenter.one(session, user);
    }

    /**
     * Duyệt yêu cầu huỷ của Groom: huỷ buổi chưa bắt đầu, kể cả đúng ngày tập (không áp chặn TRAINING_DAY_LOCKED).
     * Người gọi đã kiểm tra quyền và đã khoá ngựa của buổi.
     */
    void cancelForGroomRequest(TrainingSession session, String reason, User by) {
        if (session.getStatus() != SessionStatus.PLANNED && session.getStatus() != SessionStatus.BLOCKED) {
            throw ApiException.conflict("SESSION_NOT_CANCELABLE", "Buổi tập không còn ở trạng thái có thể huỷ.");
        }
        if (TrainingRules.hasStarted(session, now())) {
            throw ApiException.conflict("SESSION_STARTED", "Ca của buổi tập đã bắt đầu, không thể huỷ theo yêu cầu.");
        }
        markCanceled(session, reason, by);
        shifts.releaseIfEmpty(session.getSessionDate(), TrainingShiftService.shiftOf(session));
        if (session.getGroom() != null) notifyGroom(session.getGroom(), session, "Buổi tập đã bị huỷ");
    }

    private void expireCancelRequests(java.util.Collection<Long> sessionIds) {
        if (!sessionIds.isEmpty()) cancelRequests.expirePending(sessionIds, now());
    }

    private void markCanceled(TrainingSession session, String reason, User by) {
        if (session.getStatus() == SessionStatus.IN_PROGRESS) simulations.closeActiveRun(session.getId());
        session.setStatus(SessionStatus.CANCELED);
        session.setCancelReason(reason);
        session.setCanceledBy(by);
        session.setCanceledAt(now());
        expireCancelRequests(List.of(session.getId()));
    }

    // ---- đọc -----------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public TrainingSessionResponse get(Long id, AuthUser user) {
        TrainingSession session = find(id);
        TrainingAccess.checkCanView(session.getPlan().getHorse(), user);
        return presenter.one(session, user);
    }

    /**
     * Bảng lịch tập một ngày: ca sáng trước ca chiều (buổi chưa có ca suy ra từ giờ bắt đầu, không rõ xếp cuối),
     * rồi tên ngựa theo thứ tự chữ cái tiếng Việt, rồi id. Groom thấy buổi mà Groom phụ trách của đúng ngày đó là mình
     * (kể cả Groom trực thay riêng cho ngày này).
     */
    @Transactional(readOnly = true)
    public List<TrainingSessionResponse> board(LocalDate date, AuthUser user) {
        LocalDate day = date == null ? today() : date;
        return presenter.many(sessions.findBoard(day).stream()
                .filter(s -> user.role() != RoleCode.GROOM || groomOfSessionDay(s, user))
                .sorted(BOARD_ORDER)
                .toList(), user);
    }

    private static final java.text.Collator VI_COLLATOR = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("vi-VN"));

    private static final Comparator<TrainingSession> BOARD_ORDER = Comparator
            .comparingInt(TrainingSessionService::shiftRank)
            .thenComparing(s -> s.getPlan().getHorse().getName(),
                    Comparator.nullsLast((a, b) -> VI_COLLATOR.compare(a, b)))
            .thenComparing(TrainingSession::getId);

    /** 0 = ca sáng, 1 = ca chiều, 2 = không rõ. */
    private static int shiftRank(TrainingSession s) {
        var shift = s.getShift() != null ? s.getShift()
                : s.getStartTime() != null ? com.rtms.entity.enums.ShiftType.of(s.getStartTime()) : null;
        return shift == null ? 2 : shift.ordinal();
    }

    /** Groom phụ trách buổi vào đúng ngày của buổi: Groom đã giao cho buổi, nếu chưa có thì Groom chăm ngựa ngày đó. */
    private boolean groomOfSessionDay(TrainingSession s, AuthUser user) {
        User groom = s.getGroom() != null ? s.getGroom()
                : groomAssignments.groomOn(s.getPlan().getHorse(), s.getSessionDate());
        return groom != null && Objects.equals(groom.getId(), user.id());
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
        if (!session.getSessionDate().equals(today())) {
            throw ApiException.badRequest("Chỉ bắt đầu buổi tập vào ngày đã lên lịch.");
        }
        checkStartWindow(session, user);
        Horse horse = session.getPlan().getHorse();
        checkVaccinationRest(horse, session.getSessionDate());
        TrainingRules.checkCondition(horse, session.getIntensity(), lockService.isLocked(horse),
                session.getSessionDate(), settings.minAgeHeavyYears());
        session.setStatus(SessionStatus.IN_PROGRESS);
        expireCancelRequests(List.of(session.getId()));
        return presenter.one(session, user);
    }

    /**
     * Chỉ bắt đầu được từ (giờ vào ca - số phút cho phép sớm) đến hết ca. Head Trainer và Club Manager được bỏ qua.
     * Buổi cũ chưa có ca thì suy ra ca từ giờ bắt đầu.
     */
    private void checkStartWindow(TrainingSession session, AuthUser user) {
        if (user.role() == RoleCode.HEAD_TRAINER || user.role() == RoleCode.CLUB_MANAGER) return;
        com.rtms.entity.enums.ShiftType shift = session.getShift() != null ? session.getShift()
                : session.getStartTime() != null ? com.rtms.entity.enums.ShiftType.of(session.getStartTime()) : null;
        if (shift == null) return;
        java.time.LocalTime now = LocalDateTime.now(clock).toLocalTime();
        java.time.LocalTime opens = shift.start().minusMinutes(settings.startEarlyMinutes());
        if (now.isBefore(opens) || now.isAfter(shift.end())) {
            throw ApiException.conflict("SESSION_OUTSIDE_SHIFT", "Chỉ bắt đầu buổi tập trong khoảng "
                    + opens + " - " + shift.end() + " của ca " + shift.name() + ".");
        }
    }

    /** Head Trainer phụ trách hoặc Groom được giao đánh dấu Đã tập; không đánh dấu trước ngày tập. */
    @Transactional
    public TrainingSessionResponse complete(Long id, AuthUser user) {
        return complete(id, user, (String) null);
    }

    /** Như trên, kèm ghi chú hoàn thành tùy chọn (null hoặc rỗng = không ghi chú); người xác nhận lấy từ tài khoản đăng nhập. */
    @Transactional
    public TrainingSessionResponse complete(Long id, AuthUser user, String completionNote) {
        return complete(id, user, new com.rtms.dto.request.CompleteSessionRequest(completionNote));
    }

    /**
     * Chỉ buổi đang thực hiện mới hoàn thành được. Có lượt mô phỏng (runId + savedDistanceM) mà cự ly đã lưu chưa tới cự ly buổi
     * thì phải có ghi chú lý do. Hoàn thành xong thì đóng luôn lượt mô phỏng đang ghi của buổi.
     */
    @Transactional
    public TrainingSessionResponse complete(Long id, AuthUser user, com.rtms.dto.request.CompleteSessionRequest request) {
        String completionNote = request == null ? null : request.completionNote();
        TrainingSession session = findForExecution(id, user);
        // Khóa cùng hàng với start/saveBatch để mốc cuối không đổi trong khi xác nhận.
        entityManager.refresh(session, LockModeType.PESSIMISTIC_WRITE);
        requireInProgress(session);
        checkVaccinationRest(session.getPlan().getHorse(), session.getSessionDate());
        if (isUnfit(session.getPlan().getHorse())) {
            throw ApiException.conflict("Ngựa đang chấn thương hoặc cách ly, không thể đánh dấu Đã tập. "
                    + "Hãy huỷ buổi tập với lý do sức khoẻ.");
        }
        if (session.getSessionDate().isAfter(today())) {
            throw ApiException.badRequest("Chưa đến ngày tập (" + TrainingAccess.date(session.getSessionDate())
                    + "), chưa thể đánh dấu Đã tập.");
        }
        Integer saved = checkEarlyFinish(session, request, completionNote);
        session.setStatus(SessionStatus.DONE);
        session.setCompletedAt(LocalDateTime.now(clock));
        session.setPackageAtCompletion(session.getPlan().getHorse().effectivePackage());
        session.setCompletedBy(users.getReferenceById(user.id()));
        session.setCompletionNote(completionNote == null || completionNote.isBlank() ? null : completionNote.trim());
        simulations.closeActiveRun(session.getId());
        notifyVetToRecordVitals(session);
        List<TrainingRules.Warning> done = completionWarnings(session, saved);
        return presenter.one(session, user, done.stream().map(TrainingRules.Warning::message).toList(),
                done.stream().map(TrainingRules.Warning::detail).toList());
    }

    /** Cảnh báo mềm sau khi hoàn thành: quá nhiều lượt mô phỏng, hoặc chạy vượt cự ly đã lên lịch. */
    private List<TrainingRules.Warning> completionWarnings(TrainingSession session, Integer saved) {
        List<TrainingRules.Warning> out = new java.util.ArrayList<>();
        int runs = simulations.countRuns(session.getId());
        if (runs > TrainingRules.MAX_RUNS_PER_SESSION) {
            out.add(new TrainingRules.Warning("RUNS_PER_SESSION_HIGH", "Buổi tập có " + runs + " lượt chạy, nhiều hơn mức "
                    + TrainingRules.MAX_RUNS_PER_SESSION + " lượt khuyến nghị.",
                    TrainingRules.data("runs", runs, "maxRuns", TrainingRules.MAX_RUNS_PER_SESSION)));
        }
        if (saved != null && session.getDistanceM() != null && saved > session.getDistanceM()) {
            out.add(new TrainingRules.Warning("DISTANCE_OVER_PLAN", "Cự ly đã chạy (" + saved
                    + " m) vượt cự ly lên lịch (" + session.getDistanceM() + " m).",
                    TrainingRules.data("savedDistanceM", saved, "distanceM", session.getDistanceM())));
        }
        return out;
    }

    private static void requireInProgress(TrainingSession session) {
        switch (session.getStatus()) {
            case IN_PROGRESS -> { }
            case PLANNED -> throw ApiException.conflict("SESSION_NOT_STARTED",
                    "Buổi tập chưa được bắt đầu. Hãy bắt đầu buổi tập trước khi hoàn thành.");
            case DONE -> throw ApiException.conflict("SESSION_ALREADY_COMPLETED", "Buổi tập đã được hoàn thành.");
            default -> throw ApiException.conflict("SESSION_NOT_IN_PROGRESS",
                    "Chỉ hoàn thành được buổi tập đang thực hiện.");
        }
    }

    /** runId và savedDistanceM đi cùng nhau; lượt phải thuộc buổi; kết thúc sớm thì bắt buộc có ghi chú. */
    private Integer checkEarlyFinish(TrainingSession session, com.rtms.dto.request.CompleteSessionRequest request, String note) {
        if (request != null && (request.runId() == null) != (request.savedDistanceM() == null)) {
            throw ApiException.badRequest("Cần gửi cùng lúc runId và savedDistanceM.");
        }
        Integer saved = simulations.savedDistanceForCompletion(session.getId(), request == null ? null : request.runId());
        boolean early = saved != null && saved < session.getDistanceM();
        if (early && (note == null || note.isBlank())) {
            throw ApiException.badRequest("COMPLETION_NOTE_REQUIRED",
                    "Lượt mô phỏng mới chạy " + saved + " m trên " + session.getDistanceM()
                            + " m. Hãy ghi lý do kết thúc sớm.");
        }
        return saved;
    }

    private TrainingSession findForExecution(Long id, AuthUser user) {
        TrainingSession session = findAndLockHorse(id);
        Horse horse = session.getPlan().getHorse();
        boolean assignedGroom = user.role() == RoleCode.GROOM && session.getGroom() != null
                && session.getGroom().getId().equals(user.id());
        if (!assignedGroom) TrainingAccess.requireResponsibleTrainer(horse, user);
        if (lockService.isLocked(horse)) {
            throw ApiException.conflict("Ngựa đang bị khoá huấn luyện.");
        }
        return session;
    }

    /** Buổi Vừa/Nặng xong: báo bác sĩ phụ trách ngựa nhập chỉ số trong 24 giờ (BR-16). Ngựa chưa có bác sĩ thì không có ai để báo. */
    private void notifyVetToRecordVitals(TrainingSession session) {
        if (!session.vitalsRequired()) return;
        Horse horse = session.getPlan().getHorse();
        if (horse.getVet() == null) return;
        notificationService.notify(horse.getVet(), "Cần nhập chỉ số sinh tồn cho " + horse.getName(),
                "Buổi tập " + session.getIntensity().label().toLowerCase() + " ngày "
                        + TrainingAccess.date(session.getSessionDate()) + " của " + horse.getName()
                        + " đã xong. Vui lòng nhập chỉ số trong 24 giờ, sau hạn này sẽ không nhập được nữa.",
                LINK_PENDING_VITALS);
    }

    /** Kiểm tra sớm (quyền, Đã tập, chưa đánh giá, trong 48 giờ) trước khi tải video lên; không khoá, evaluate kiểm tra lại. */
    @Transactional(readOnly = true)
    public void precheckEvaluate(Long id, AuthUser user) {
        TrainingSession session = find(id);
        requireEvaluable(session, user);
        requireInEvaluationWindow(session);
    }

    private void requireEvaluable(TrainingSession session, AuthUser user) {
        TrainingAccess.requireResponsibleTrainer(session.getPlan().getHorse(), user);
        if (session.getStatus() != SessionStatus.DONE) {
            throw ApiException.badRequest("Chỉ đánh giá được buổi tập đã tập xong.");
        }
        if (session.getEvaluatedAt() != null) {
            throw ApiException.badRequest("Buổi tập này đã được đánh giá.");
        }
    }

    private void requireInEvaluationWindow(TrainingSession session) {
        LocalDateTime doneAt = session.getCompletedAt() != null ? session.getCompletedAt()
                : session.getSessionDate().plusDays(1).atStartOfDay();
        if (now().isAfter(doneAt.plus(EVALUATION_WINDOW))) {
            throw ApiException.badRequest("Đã quá 48 giờ kể từ khi buổi tập kết thúc, không thể ghi đánh giá nữa.");
        }
    }

    @Transactional
    public TrainingSessionResponse evaluate(Long id, EvaluateSessionRequest request, AuthUser user) {
        return evaluate(id, request, user, List.of());
    }

    /** Đánh giá; {@code storedVideoUrls} là URL video đã tải lên kho lưu trữ (đặt sau link JSON, giữ thứ tự). */
    @Transactional
    public TrainingSessionResponse evaluate(Long id, EvaluateSessionRequest request, AuthUser user, List<String> storedVideoUrls) {
        TrainingSession session = findAndLockHorse(id);
        // Đọc lại có khoá: sau khi chờ khoá ngựa, đọc thường vẫn thấy ảnh chụp cũ (REPEATABLE READ).
        entityManager.refresh(session, LockModeType.PESSIMISTIC_WRITE);
        requireEvaluable(session, user);
        if (request.rating() == null || request.rating() < 1 || request.rating() > 5) {
            throw ApiException.badRequest("Điểm đánh giá từ 1 đến 5.");
        }
        if (request.videoUrls() != null && request.videoUrls().stream().filter(java.util.Objects::nonNull).map(String::trim)
                .filter(u -> !u.isEmpty()).anyMatch(u -> !VIDEO_URL.matcher(u).matches())) {
            throw ApiException.badRequest("Link video phải bắt đầu bằng http:// hoặc https://.");
        }
        requireInEvaluationWindow(session);

        session.setRating(request.rating());
        session.setTrainerComment(blankToNull(request.comment()));
        session.setEvaluatedAt(now());
        if (request.videoUrls() != null) {
            request.videoUrls().stream().map(String::trim).filter(u -> !u.isEmpty()).distinct()
                    .forEach(u -> session.getVideos().add(SessionVideo.builder().session(session).videoUrl(u).build()));
        }
        if (storedVideoUrls != null) {
            storedVideoUrls.forEach(u -> session.getVideos().add(SessionVideo.builder().session(session).videoUrl(u).build()));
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
            expireCancelRequests(List.of(s.getId()));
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
                        LINK_SCHEDULE, today().atStartOfDay());
            }
        }
        return marked;
    }

    // ---- khoá huấn luyện (BR-14) ---------------------------------------------------------------------

    /** Chạy trong giao dịch gỡ khóa, khi đã giữ khóa ghi trên ngựa. */
    @Transactional
    public int finishTrainingBeforeRecovery(Long horseId, LocalDateTime liftedAt) {
        planService.closeBeforeRecovery(horseId, liftedAt);
        var remaining = sessions.findByPlan_Horse_IdAndStatusInOrderByIdAsc(horseId,
                List.of(SessionStatus.PLANNED, SessionStatus.BLOCKED, SessionStatus.IN_PROGRESS));
        for (var session : remaining) {
            markCanceled(session, "Đóng giáo án cũ sau khi gỡ khóa. Cần lập giáo án Hồi phục.", null);
            if (session.getGroom() != null) notifyGroom(session.getGroom(), session, "Buổi tập đã bị hủy");
        }
        remaining.forEach(s -> shifts.releaseIfEmpty(s.getSessionDate(), TrainingShiftService.shiftOf(s)));
        return remaining.size();
    }

    @Transactional
    public int cancelDemandingSessions(Long horseId, String reason) {
        return cancelForLock(sessions.findFutureDemanding(horseId, today()), reason);
    }

    @Transactional
    public int cancelDemandingSessionsOfLockedHorses() {
        List<Long> lockedIds = lockService.openLockedHorseIds();
        List<TrainingSession> affected = sessions.findFutureDemandingOfLocked(today(),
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
            boolean unfit = isUnfit(horse);
            if ((s.getStatus() != SessionStatus.PLANNED && s.getStatus() != SessionStatus.BLOCKED)
                    || s.getIntensity() == SessionIntensity.LIGHT && !unfit
                    || s.getSessionDate().isBefore(today()) || !(lockService.isLocked(horse) || unfit)) {
                continue;
            }
            markCanceled(s, reason, null);
            byHorse.computeIfAbsent(horse.getId(), k -> new java.util.ArrayList<>()).add(s);
        }
        byHorse.values().forEach(list -> list.forEach(s -> shifts.releaseIfEmpty(s.getSessionDate(),
                TrainingShiftService.shiftOf(s))));
        byHorse.values().forEach(list -> {
            Horse horse = list.get(0).getPlan().getHorse();
            if (horse.getTrainer() != null) {
                notificationService.notify(horse.getTrainer(), "Khoá huấn luyện: đã huỷ buổi tập của " + horse.getName(),
                        "Ngựa " + horse.getName() + " không tập được nên " + list.size()
                                + " buổi tập sắp tới đã bị huỷ. Lý do: " + reason, LINK_SCHEDULE);
            }
            list.forEach(s -> {
                if (s.getGroom() != null) notifyGroom(s.getGroom(), s, "Buổi tập đã bị huỷ");
            });
        });
        return byHorse.values().stream().mapToInt(List::size).sum();
    }

    // ---- hỗ trợ --------------------------------------------------------------------------------------

    private List<TrainingRules.Warning> checkRules(TrainingPlan plan, Horse horse, SaveTrainingSessionRequest r, Long excludeId) {
        LocalDate weekStart = TrainingRules.weekStart(r.sessionDate());
        List<TrainingSession> horseSessions = sessions.findOfHorse(horse.getId(), weekStart.minusDays(7),
                weekStart.plusDays(8), TrainingRules.COUNTED);
        List<TrainingSession> planSessions = sessions.findByPlan_IdOrderBySessionDateAscStartTimeAscIdAsc(plan.getId());
        var candidate = new TrainingRules.Candidate(plan, r.sessionDate(), r.shift().start(), r.distanceM(), r.intensity(), excludeId);
        var limits = new TrainingRules.Limits(settings.maxWeeklyIncreasePct(), settings.minAgeHeavyYears());
        if (horse.effectivePackage() == com.rtms.entity.enums.ServicePackage.BASIC) {
            TrainingRules.checkPackageIntensity(candidate);
            TrainingRules.checkPackageWeekly(candidate, horseSessions, packageSettings.basicMaxSessionsPerWeek());
        }
        checkVaccinationRest(horse, r.sessionDate());
        return TrainingRules.checkDetailed(candidate, horse, lockService.isLocked(horse), horseSessions, planSessions,
                limits, now());
    }

    /** Head Trainer phụ trách hoặc Club Manager xếp/sửa buổi; ngựa phải còn ở CLB và đã có Head Trainer phụ trách. */
    /**
     * Xem trước Groom sẽ được giao cho ngựa vào ngày date, đúng quy tắc lúc lưu lịch (trực thay trước, rồi Groom chính; chỉ
     * tính người đang hoạt động). Không đổi dữ liệu, không giữ chỗ.
     */
    @Transactional(readOnly = true)
    public com.rtms.dto.response.AssigneePreviewResponse previewAssignee(Long horseId, LocalDate date, AuthUser user) {
        Horse horse = horses.findById(horseId).orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        TrainingAccess.requireTrainerOrManager(horse, user);
        boolean substitute = groomAssignments.coverageOn(horse.getId(), date).isPresent();
        User groom = groomAssignments.groomOn(horse, date);
        User primary = GroomAssignmentService.primaryOf(horse);
        return new com.rtms.dto.response.AssigneePreviewResponse(
                groom != null && groom.isActive() ? com.rtms.dto.response.AssigneePreviewResponse.Person.of(groom) : null,
                substitute, com.rtms.dto.response.AssigneePreviewResponse.Person.of(primary));
    }

    private void requireCanSchedule(Horse horse, AuthUser user) {
        TrainingAccess.requireTrainerOrManager(horse, user);
        if (horse.getLifeStatus() != LifeStatus.ACTIVE) {
            throw ApiException.badRequest("Ngựa không còn ở trung tâm huấn luyện nên không thể xếp buổi tập.");
        }
        if (horse.getTrainer() == null) {
            throw ApiException.badRequest("Ngựa chưa có Head Trainer phụ trách, vui lòng phân công trước khi xếp buổi tập.");
        }
    }

    /** Thời điểm hiện tại theo giờ Việt Nam (đồng hồ có thể thay trong test). */
    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** Ngày hiện tại theo giờ Việt Nam. */
    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Chấn thương hoặc cách ly: ngoại lệ sức khoẻ cho việc huỷ trong ngày tập, và huỷ cả buổi Nhẹ. */
    private static boolean isUnfit(Horse horse) {
        return horse.getHealthStatus() == HealthStatus.INJURED || horse.getHealthStatus() == HealthStatus.QUARANTINE;
    }

    private void requireHorseFreeInShift(Horse horse, SaveTrainingSessionRequest r, Long excludeId) {
        if (shifts.horseHasSession(horse, r.sessionDate(), r.shift(), excludeId)) {
            throw ApiException.conflict("SHIFT_ALREADY_BOOKED_FOR_HORSE", "Ngựa " + horse.getName() + " đã có buổi tập ca "
                    + TrainingShiftService.label(r.shift()) + " ngày " + TrainingAccess.date(r.sessionDate()) + ".");
        }
    }

    /**
     * Groom phụ trách ngựa vào ngày tập (Groom chính hoặc người trực thay), do hệ thống tự lấy; Head Trainer không chọn.
     * Ngựa chưa có Groom nào thì không xếp được buổi để không có buổi tập nào không ai chuẩn bị.
     */
    private User groomForDay(Horse horse, LocalDate date) {
        User groom = GroomAssignmentService.currentGroom(horse, date);
        if (groom == null || !groom.isActive()) {
            throw ApiException.conflict("NO_GROOM_ASSIGNED", "Ngựa " + horse.getName()
                    + " chưa có Groom phụ trách vào ngày " + TrainingAccess.date(date) + ".");
        }
        return groom;
    }

    /** Giành ca mới và khoá ca cũ theo thứ tự (ngày, ca) tăng dần để hai yêu cầu dời ngược chiều không chờ nhau. */
    private void claimInOrder(LocalDate oldDate, ShiftType oldShift, SaveTrainingSessionRequest r, User holder, Long sessionId) {
        record Key(LocalDate date, ShiftType shift) { }
        var keys = new java.util.TreeSet<Key>(Comparator.comparing(Key::date).thenComparing(Key::shift));
        keys.add(new Key(r.sessionDate(), r.shift()));
        if (oldShift != null) keys.add(new Key(oldDate, oldShift));
        for (Key k : keys) {
            if (k.date().equals(r.sessionDate()) && k.shift() == r.shift()) {
                shifts.claim(k.date(), k.shift(), holder, sessionId);
            } else {
                shifts.lock(k.date(), k.shift());
            }
        }
    }

    /** Cảnh báo (không chặn) khi ca tập trùng ca khám định kỳ của khu chuồng của ngựa. */
    private java.util.Optional<TrainingRules.Warning> routineExamWarning(Horse horse, SaveTrainingSessionRequest r) {
        if (horse.getStall() == null || horse.getStall().getArea() == null) return java.util.Optional.empty();
        Integer areaId = horse.getStall().getArea().getId();
        return routineExams.calendarBetween(r.sessionDate(), r.sessionDate()).stream()
                .filter(round -> areaId.equals(round.areaId()) && round.shiftType() == r.shift())
                .findFirst().map(round -> new TrainingRules.Warning("ROUTINE_EXAM_SAME_SHIFT", "Khu " + round.areaName()
                        + " có lịch khám định kỳ ca " + TrainingShiftService.label(r.shift()) + " ngày "
                        + TrainingAccess.date(r.sessionDate()) + ", buổi tập trùng ca khám.",
                        TrainingRules.data("date", r.sessionDate().toString(), "shift", r.shift().name())));
    }

    /**
     * Đổi Head Trainer phụ trách: huỷ buổi Đã lên lịch và Tạm chặn từ hôm nay trở đi của ngựa, trả ca, báo Head Trainer mới.
     * Chạy đồng bộ trong giao dịch đổi người phụ trách; buổi Đang tập, Đã tập, Huỷ, Bỏ lỡ giữ nguyên.
     */
    @org.springframework.context.event.EventListener
    @Transactional
    public void onTrainerChanged(HorseTrainerChanged event) {
        List<TrainingSession> future = sessions.findFutureOpenOfHorse(event.horseId(), today());
        if (future.isEmpty()) return;
        entityManager.flush();
        Horse horse = future.get(0).getPlan().getHorse();
        for (TrainingSession s : future) {
            markCanceled(s, "Đổi Head Trainer phụ trách, ngựa cần được đặt lại lịch.", null);
        }
        future.forEach(s -> shifts.releaseIfEmpty(s.getSessionDate(), TrainingShiftService.shiftOf(s)));
        future.stream().map(TrainingSession::getGroom).filter(Objects::nonNull).distinct().forEach(g ->
                notificationService.notify(g, "Buổi tập đã bị huỷ", "Các buổi tập sắp tới của ngựa " + horse.getName()
                        + " đã bị huỷ vì đổi Head Trainer phụ trách.", LINK_SCHEDULE));
        if (horse.getTrainer() != null) {
            notificationService.notify(horse.getTrainer(), "Cần đặt lại lịch tập cho " + horse.getName(),
                    future.size() + " buổi tập sắp tới của " + horse.getName() + " đã bị huỷ do đổi Head Trainer phụ trách. "
                            + "Vui lòng đặt lại ca tập.", LINK_SCHEDULE);
        }
    }


    private void requirePlanned(TrainingSession session, String message) {
        if (session.getStatus() != SessionStatus.PLANNED) throw ApiException.badRequest(message);
    }

    private static boolean caresFor(Horse horse, AuthUser user) {
        return GroomAssignmentService.caresForToday(horse, user.id());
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
