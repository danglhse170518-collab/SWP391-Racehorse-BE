package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AssignHorseGroomRequest;
import com.rtms.dto.request.CreateGroomCoverageRequest;
import com.rtms.dto.response.GroomCoverageResponse;
import com.rtms.dto.response.GroomWorkloadResponse;
import com.rtms.dto.response.GroomWorkloadResponse.HorseBrief;
import com.rtms.dto.response.HorseGroomResponse;
import com.rtms.entity.CareTask;
import com.rtms.entity.GroomCoverage;
import com.rtms.entity.GroomLeaveRequest;
import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.entity.User;
import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.entity.enums.CoverageMode;
import com.rtms.entity.enums.GroomLeaveStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.RoleCode;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.exception.ApiException;
import com.rtms.repository.CareTaskRepository;
import com.rtms.repository.GroomCoverageRepository;
import com.rtms.repository.GroomLeaveRequestRepository;
import com.rtms.repository.HorseRepository;
import com.rtms.repository.TrainingSessionRepository;
import com.rtms.repository.UserRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Groom chính của từng ngựa và trực thay. Mỗi Groom chăm tối đa groom.max_horses ngựa (mặc định 2), tính cả ngựa chính lẫn
 * ngựa trực thay trong cùng thời gian. Một ngựa chỉ có một người trực thay tại một thời điểm.
 */
@Service
@RequiredArgsConstructor
public class GroomAssignmentService {
    static final LocalDate OPEN_END = LocalDate.of(9999, 12, 31);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String LINK_GROOM = "/groom/care-tasks";
    private static final String LINK_SESSIONS = "/training/schedule";
    private static final String LINK_MANAGER = "/manager/groom-leaves";
    private static volatile GroomAssignmentService instance;

    private final GroomCoverageRepository coverages;
    private final GroomLeaveRequestRepository leaves;
    private final HorseRepository horses;
    private final UserRepository users;
    private final CareTaskRepository careTasks;
    private final NotificationService notifications;
    private final AdmissionSettings settings;
    private final TrainingSessionRepository trainingSessions;
    private final Clock clock;

    @PostConstruct
    void register() {
        instance = this;
    }

    // ---------- Ai đang chăm ngựa ----------

    /** Groom chính: theo hồ sơ ngựa, hoặc Groom của ô chuồng khi hồ sơ chưa có (dữ liệu cũ). */
    public static User primaryOf(Horse horse) {
        if (horse.getGroom() != null) return horse.getGroom();
        return horse.getStall() == null ? null : horse.getStall().getGroom();
    }

    /** Dùng trong các kiểm tra quyền dạng static: Groom chính hoặc Groom đang trực thay hôm nay. */
    public static boolean caresForToday(Horse horse, Long userId) {
        GroomAssignmentService service = instance;
        if (service == null) {
            User primary = primaryOf(horse);
            return primary != null && primary.getId().equals(userId);
        }
        return service.caresFor(horse, userId, LocalDate.now());
    }

    /** Người đang chăm ngựa vào ngày date, dùng ở các service chưa tiêm phụ thuộc. */
    public static User currentGroom(Horse horse, LocalDate date) {
        GroomAssignmentService service = instance;
        return service == null ? primaryOf(horse) : service.groomOn(horse, date);
    }

    /** Ngựa Groom đang chăm hôm nay (chính hoặc trực thay). */
    static List<Horse> horsesCaredToday(Long groomId) {
        GroomAssignmentService service = instance;
        return service == null ? List.of() : service.horsesCaredBy(groomId, LocalDate.now());
    }

    /** Khu có ngựa Groom đang chăm hôm nay. */
    static Set<Integer> areasCaredToday(Long groomId) {
        GroomAssignmentService service = instance;
        return service == null ? Set.of() : service.areaIdsCaredBy(groomId, LocalDate.now());
    }

    /** Ngựa vừa vào ô chuồng: Groom của ô thành Groom chính nếu còn dưới giới hạn, nếu không báo Manager. */
    static void onAdmission(Horse horse) {
        GroomAssignmentService service = instance;
        if (service != null) service.adoptStallGroom(horse);
    }

    void adoptStallGroom(Horse horse) {
        User groom = horse.getStall() == null ? null : horse.getStall().getGroom();
        if (groom == null || horse.getGroom() != null) return;
        if (loadOf(groom.getId(), LocalDate.now(), OPEN_END, horse.getId()).size() < limit()) {
            horse.setGroom(groom);
        } else {
            notifications.notifyRole(RoleCode.CLUB_MANAGER, "Groom đã đủ ngựa",
                    "Ngựa " + horse.getName() + " vào ô " + horse.getStall().getCode() + " nhưng " + groom.getFullName()
                            + " đã chăm " + limit() + " ngựa. Vui lòng giao Groom khác cho ngựa.", "/manager/horses");
        }
    }

    /** Lý do chưa thể vô hiệu hoá Groom: còn ngựa chính hoặc còn trực thay cần bàn giao trước. */
    static List<String> handoverBlockers(Long groomId) {
        GroomAssignmentService service = instance;
        if (service == null) return List.of();
        List<String> blockers = new ArrayList<>();
        List<String> own = service.horses.findPrimaryOfGroom(groomId).stream()
                .filter(h -> h.getGroom() != null && h.getGroom().getId().equals(groomId)).map(Horse::getName).toList();
        if (!own.isEmpty()) {
            blockers.add("Còn " + own.size() + " ngựa do Groom này phụ trách (" + String.join(", ", own)
                    + "). Vui lòng giao hẳn từng ngựa cho Groom mới trước.");
        }
        List<String> covering = service.coverages.findOverlappingForSubstitute(groomId, LocalDate.now(), OPEN_END)
                .stream().map(c -> c.getHorse().getName()).distinct().toList();
        if (!covering.isEmpty()) {
            blockers.add("Groom đang hoặc sắp trực thay " + String.join(", ", covering)
                    + ". Vui lòng kết thúc hoặc đổi người trực thay trước.");
        }
        return blockers;
    }

    @Transactional(readOnly = true)
    public Optional<GroomCoverage> coverageOn(Long horseId, LocalDate date) {
        return coverages.findOnDate(horseId, date).stream().findFirst();
    }

    /** Người chăm ngựa vào ngày date: Groom trực thay nếu có, nếu không là Groom chính. */
    @Transactional(readOnly = true)
    public User groomOn(Horse horse, LocalDate date) {
        if (horse.getId() == null) return primaryOf(horse);
        return coverageOn(horse.getId(), date).map(GroomCoverage::getSubstitute).orElseGet(() -> primaryOf(horse));
    }

    @Transactional(readOnly = true)
    public boolean caresFor(Horse horse, Long userId, LocalDate date) {
        User groom = groomOn(horse, date);
        return groom != null && groom.getId().equals(userId);
    }

    /** Ngựa Groom chăm vào ngày date: ngựa chính không có người trực thay và ngựa đang trực thay. */
    @Transactional(readOnly = true)
    public List<Horse> horsesCaredBy(Long groomId, LocalDate date) {
        Map<Long, Horse> result = new LinkedHashMap<>();
        for (Horse h : horses.findPrimaryOfGroom(groomId)) {
            if (coverageOn(h.getId(), date).isEmpty()) result.put(h.getId(), h);
        }
        for (GroomCoverage c : coverages.findCoveringOn(groomId, date)) {
            Horse h = c.getHorse();
            if (!h.isDeleted() && h.getLifeStatus() == LifeStatus.ACTIVE && h.getStall() != null) result.putIfAbsent(h.getId(), h);
        }
        return new ArrayList<>(result.values());
    }

    /** Các khu có ngựa Groom đang chăm hôm nay (quyền dùng vật tư theo khu). */
    @Transactional(readOnly = true)
    public Set<Integer> areaIdsCaredBy(Long groomId, LocalDate date) {
        return horsesCaredBy(groomId, date).stream().map(h -> h.getStall().getArea().getId())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    // ---------- Giới hạn số ngựa mỗi Groom ----------

    /** Số ngựa tối đa mỗi Groom (system_settings groom.max_horses), dùng chung cho tiếp nhận và trực thay. */
    public int limit() {
        return settings.groomMaxHorses();
    }

    /** Số ngựa Groom đang chăm từ hôm nay: ngựa chính và ngựa trực thay, không tính excludeHorseId. */
    public int loadToday(Long groomId, Long excludeHorseId) {
        return loadOf(groomId, LocalDate.now(), OPEN_END, excludeHorseId).size();
    }

    /** Các ngựa Groom chăm trong [from, to]: ngựa chính và ngựa trực thay, bỏ excludeHorseId. */
    Set<Long> loadOf(Long groomId, LocalDate from, LocalDate to, Long excludeHorseId) {
        Set<Long> ids = new LinkedHashSet<>();
        horses.findPrimaryOfGroom(groomId).forEach(h -> ids.add(h.getId()));
        coverages.findOverlappingForSubstitute(groomId, from, to).forEach(c -> ids.add(c.getHorse().getId()));
        if (excludeHorseId != null) ids.remove(excludeHorseId);
        return ids;
    }

    public User activeGroom(Long id) {
        User groom = users.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy Groom."));
        if (!groom.isActive() || groom.getRole().getCode() != RoleCode.GROOM) {
            throw ApiException.badRequest(groom.getFullName() + " không phải Groom đang hoạt động.");
        }
        return groom;
    }

    private Horse activeHorse(Long id) {
        Horse horse = horses.findById(id).filter(h -> !h.isDeleted())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ngựa."));
        if (horse.getLifeStatus() != LifeStatus.ACTIVE || horse.getStall() == null) {
            throw ApiException.badRequest("Ngựa " + horse.getName() + " không còn được chăm sóc tại trung tâm.");
        }
        return horse;
    }

    // ---------- Giao hẳn ngựa ----------

    /** Manager giao hẳn ngựa cho Groom chính mới (đổi người, hoặc khi Groom cũ nghỉ việc). */
    @Transactional
    public HorseGroomResponse assignPrimary(Long horseId, AssignHorseGroomRequest req, AuthUser actor) {
        Horse horse = activeHorse(horseId);
        User groom = activeGroom(req.groomId());
        User old = primaryOf(horse);
        if (old != null && old.getId().equals(groom.getId())) {
            throw ApiException.badRequest("Ngựa " + horse.getName() + " đã do " + groom.getFullName() + " phụ trách.");
        }
        LocalDate today = LocalDate.now();
        Set<Long> load = loadOf(groom.getId(), today, OPEN_END, horse.getId());
        if (load.size() >= limit()) {
            throw limit(groom, load.size());
        }
        horse.setGroom(groom);
        horse.getStall().setGroom(groom);
        int moved = old == null ? moveTasks(horse, today, OPEN_END, null, groom, true)
                : moveTasks(horse, today, OPEN_END, old, groom, false);
        for (GroomCoverage c : coverages.findOverlappingForHorse(horse.getId(), today, OPEN_END)) {
            if (c.getSubstitute().getId().equals(groom.getId())) {
                endCoverage(c, today, users.getReferenceById(actor.id()), false); // người trực thay thành Groom chính
            } else {
                c.setPrimaryGroom(groom);
            }
        }
        syncTrainingSessions(horse, today, OPEN_END);
        notifications.notify(groom, "Bạn phụ trách ngựa mới",
                "Bạn là Groom chính của ngựa " + horse.getName() + " (ô " + horse.getStall().getCode() + ").", LINK_GROOM);
        if (old != null && old.isActive()) {
            notifications.notify(old, "Ngựa đã giao cho người khác",
                    "Ngựa " + horse.getName() + " đã giao cho " + groom.getFullName() + ".", LINK_GROOM);
        }
        return new HorseGroomResponse(horse.getId(), horse.getCode(), horse.getName(), groom.getId(),
                groom.getFullName(), old == null ? null : old.getId(), old == null ? null : old.getFullName(), moved);
    }

    // ---------- Trực thay ----------

    /** Manager bố trí trực thay một ngựa từ hôm nay, không qua yêu cầu nghỉ. */
    @Transactional
    public GroomCoverageResponse cover(CreateGroomCoverageRequest req, AuthUser actor) {
        Horse horse = activeHorse(req.horseId());
        LocalDate today = LocalDate.now();
        LocalDate to = endOf(req.mode(), today, req.endDate());
        GroomCoverage c = createCoverage(horse, activeGroom(req.substituteId()), today, to, req.mode(),
                req.reason().trim(), users.findById(actor.id()).orElseThrow(), null);
        return GroomCoverageResponse.from(c);
    }

    /** Ngày cuối của trực thay theo thời hạn đã chọn; null là đến khi Groom chính quay lại. */
    static LocalDate endOf(CoverageMode mode, LocalDate from, LocalDate endDate) {
        return switch (mode) {
            case DAY -> from;
            case UNTIL_DATE -> {
                if (endDate == null) throw ApiException.badRequest("Vui lòng chọn ngày kết thúc trực thay.");
                if (endDate.isBefore(from)) {
                    throw ApiException.badRequest("Ngày kết thúc trực thay phải từ " + from.format(DATE) + " trở đi.");
                }
                yield endDate;
            }
            case UNTIL_RETURN -> null;
        };
    }

    /** Lưu trực thay sau khi kiểm tra trùng và giới hạn; chuyển việc chưa làm trong thời gian đó sang người trực. */
    GroomCoverage createCoverage(Horse horse, User substitute, LocalDate from, LocalDate to, CoverageMode mode,
                                 String reason, User approver, GroomLeaveRequest leave) {
        User primary = primaryOf(horse);
        if (primary != null && primary.getId().equals(substitute.getId())) {
            throw ApiException.badRequest(substitute.getFullName() + " đang là Groom chính của ngựa " + horse.getName() + ".");
        }
        LocalDate end = to == null ? OPEN_END : to;
        if (!coverages.findOverlappingForHorse(horse.getId(), from, end).isEmpty()) {
            throw ApiException.conflict("COVERAGE_OVERLAP", "Ngựa " + horse.getName()
                    + " đã có người trực thay trong thời gian này.");
        }
        if (!leaves.findOverlapping(substitute.getId(), List.of(GroomLeaveStatus.APPROVED), from, end).isEmpty()) {
            throw ApiException.conflict("SUBSTITUTE_ON_LEAVE", substitute.getFullName() + " đang nghỉ trong thời gian này.");
        }
        Set<Long> load = loadOf(substitute.getId(), from, end, horse.getId());
        if (load.size() >= limit()) throw limit(substitute, load.size());

        GroomCoverage c = coverages.save(GroomCoverage.builder().horse(horse).primaryGroom(primary)
                .substitute(substitute).startDate(from).endDate(to).mode(mode).reason(reason).approvedBy(approver)
                .leave(leave).createdAt(LocalDateTime.now()).build());
        moveTasks(horse, from, end, null, substitute, true);
        syncTrainingSessions(horse, from, end);
        String period = period(from, to);
        notifications.notify(substitute, "Bạn được phân công trực thay",
                "Trực thay chăm ngựa " + horse.getName() + " (ô " + horse.getStall().getCode() + ") " + period
                        + ". Lý do: " + reason, LINK_GROOM);
        if (primary != null && primary.isActive()) {
            notifications.notify(primary, "Đã có người trực thay",
                    substitute.getFullName() + " trực thay ngựa " + horse.getName() + " " + period + ".", LINK_GROOM);
        }
        return c;
    }

    /** Manager kết thúc trực thay; Groom chính làm lại từ returnDate (trống là hôm nay). */
    @Transactional
    public GroomCoverageResponse end(Long id, LocalDate returnDate, AuthUser actor) {
        GroomCoverage c = coverages.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy trực thay."));
        LocalDate date = returnDate == null ? LocalDate.now() : returnDate;
        if (c.getEndDate() != null && c.getEndDate().isBefore(date)) {
            throw ApiException.conflict("Trực thay này đã kết thúc.");
        }
        endCoverage(c, date, users.findById(actor.id()).orElseThrow(), true);
        return GroomCoverageResponse.from(c);
    }

    /** Kết thúc từ returnDate: việc chưa làm từ ngày đó của người trực thay trả về Groom chính. */
    void endCoverage(GroomCoverage c, LocalDate returnDate, User actor, boolean moveBack) {
        if (returnDate.isBefore(LocalDate.now())) throw ApiException.badRequest("Ngày quay lại không được ở quá khứ.");
        Horse horse = c.getHorse();
        User primary = primaryOf(horse);
        if (moveBack && primary != null) moveTasks(horse, returnDate, OPEN_END, c.getSubstitute(), primary, false);
        c.setEndDate(returnDate.minusDays(1));
        c.setEndedAt(LocalDateTime.now());
        c.setEndedBy(actor);
        if (moveBack) syncTrainingSessions(horse, returnDate, OPEN_END);
        if (c.getSubstitute().isActive()) {
            notifications.notify(c.getSubstitute(), "Kết thúc trực thay",
                    "Từ " + returnDate.format(DATE) + " bạn không còn trực thay ngựa " + horse.getName() + ".", LINK_GROOM);
        }
    }

    /** Ngựa rời trung tâm: các trực thay chưa hết dừng ở ngày rời. */
    @Transactional
    public void endAllForHorse(Horse horse, LocalDate departureDate) {
        for (GroomCoverage c : coverages.findOverlappingForHorse(horse.getId(), departureDate, OPEN_END)) {
            c.setEndDate(departureDate.isBefore(c.getStartDate()) ? c.getStartDate().minusDays(1) : departureDate);
            c.setEndedAt(LocalDateTime.now());
        }
    }

    /** Chuyển việc chưa làm của ngựa trong [from, to]; fromGroom null hoặc anyGroom thì chuyển mọi việc. */
    private int moveTasks(Horse horse, LocalDate from, LocalDate to, User fromGroom, User toGroom, boolean anyGroom) {
        int moved = 0;
        for (CareTask t : careTasks.findByHorse_IdAndStatusAndTaskDateGreaterThanEqual(horse.getId(),
                CareTaskStatus.PENDING, from)) {
            if (t.getTaskDate().isAfter(to)) continue;
            if (!anyGroom && (t.getGroom() == null || fromGroom == null || !t.getGroom().getId().equals(fromGroom.getId()))) {
                continue;
            }
            if (t.getGroom() != null && t.getGroom().getId().equals(toGroom.getId())) continue;
            t.setGroom(toGroom);
            moved++;
        }
        return moved;
    }

    /**
     * Đưa Groom của các buổi tập chưa bắt đầu (Đã lên lịch hoặc Tạm chặn) của ngựa trong [from, to] về đúng người đang
     * chăm ngựa vào ngày tập (trực thay hoặc Groom chính), rồi báo người nhận và người mất buổi, mỗi người một thông báo gộp.
     */
    private void syncTrainingSessions(Horse horse, LocalDate from, LocalDate to) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate start = from.isBefore(now.toLocalDate()) ? now.toLocalDate() : from;
        if (start.isAfter(to)) return;
        Map<Long, List<TrainingSession>> gained = new LinkedHashMap<>();
        Map<Long, List<TrainingSession>> lost = new LinkedHashMap<>();
        Map<Long, User> people = new HashMap<>();
        List<TrainingSession> open = new ArrayList<>(trainingSessions.findOfHorse(horse.getId(), start, to,
                EnumSet.of(SessionStatus.PLANNED, SessionStatus.BLOCKED)));
        open.sort(Comparator.comparing(TrainingSession::getSessionDate).thenComparing(TrainingSession::getId));
        for (TrainingSession s : open) {
            if (TrainingRules.hasStarted(s, now)) continue;
            User target = groomOn(horse, s.getSessionDate());
            User old = s.getGroom();
            if (target == null || (old != null && old.getId().equals(target.getId()))) continue;
            s.setGroom(target);
            people.put(target.getId(), target);
            gained.computeIfAbsent(target.getId(), k -> new ArrayList<>()).add(s);
            if (old != null) {
                people.put(old.getId(), old);
                lost.computeIfAbsent(old.getId(), k -> new ArrayList<>()).add(s);
            }
        }
        gained.forEach((id, list) -> notifications.notify(people.get(id), "Bạn được giao buổi tập của ngựa " + horse.getName(),
                "Bạn được giao " + list.size() + " buổi tập của ngựa " + horse.getName() + ": " + dates(list) + ".",
                LINK_SESSIONS));
        lost.forEach((id, list) -> {
            User u = people.get(id);
            if (u.isActive()) {
                notifications.notify(u, "Buổi tập đã giao cho Groom khác", list.size() + " buổi tập của ngựa "
                        + horse.getName() + " đã giao cho Groom khác: " + dates(list) + ".", LINK_SESSIONS);
            }
        });
    }

    private static String dates(List<TrainingSession> list) {
        return list.stream().map(s -> s.getSessionDate().format(DATE) + (s.getShift() == null ? ""
                : s.getShift() == com.rtms.entity.enums.ShiftType.MORNING ? " (sáng)" : " (chiều)"))
                .collect(Collectors.joining(", "));
    }

    private ApiException limit(User groom, int current) {
        return ApiException.conflict("GROOM_LIMIT", groom.getFullName() + " đã chăm " + current
                + " ngựa trong thời gian này (tối đa " + limit() + ", tính cả ngựa chính và ngựa trực thay).");
    }

    static String period(LocalDate from, LocalDate to) {
        if (to == null) return "từ " + from.format(DATE) + " đến khi Groom chính quay lại";
        if (to.equals(from)) return "trong ngày " + from.format(DATE);
        return "từ " + from.format(DATE) + " đến " + to.format(DATE);
    }

    // ---------- Xem ----------

    /** Trực thay đang diễn ra hoặc sắp tới. */
    @Transactional(readOnly = true)
    public List<GroomCoverageResponse> current() {
        return coverages.findCurrentFrom(LocalDate.now()).stream().map(GroomCoverageResponse::from).toList();
    }

    /** Ngựa Groom đang trực thay hoặc sắp trực thay. */
    @Transactional(readOnly = true)
    public List<GroomCoverageResponse> mine(AuthUser user) {
        LocalDate today = LocalDate.now();
        return coverages.findOverlappingForSubstitute(user.id(), today, OPEN_END).stream()
                .map(GroomCoverageResponse::from).toList();
    }

    /** Số ngựa của từng Groom; overLimitOnly để Manager thấy các Groom cần phân lại trước khi áp dụng giới hạn. */
    @Transactional(readOnly = true)
    public List<GroomWorkloadResponse> workload(boolean overLimitOnly) {
        LocalDate today = LocalDate.now();
        Map<Long, List<Horse>> primary = new LinkedHashMap<>();
        Map<Long, User> grooms = new LinkedHashMap<>();
        users.findByRole_CodeAndActiveTrue(RoleCode.GROOM).forEach(u -> grooms.put(u.getId(), u));
        for (Horse h : horses.findActiveWithStall()) {
            User p = primaryOf(h);
            if (p == null) continue;
            grooms.putIfAbsent(p.getId(), p);
            primary.computeIfAbsent(p.getId(), k -> new ArrayList<>()).add(h);
        }
        List<GroomWorkloadResponse> result = new ArrayList<>();
        for (User g : grooms.values()) {
            List<Horse> mine = primary.getOrDefault(g.getId(), List.of());
            List<Horse> covering = coverages.findCoveringOn(g.getId(), today).stream().map(GroomCoverage::getHorse)
                    .filter(h -> !h.isDeleted() && h.getLifeStatus() == LifeStatus.ACTIVE).toList();
            Set<Long> all = new LinkedHashSet<>();
            mine.forEach(h -> all.add(h.getId()));
            covering.forEach(h -> all.add(h.getId()));
            boolean over = all.size() > limit();
            if (overLimitOnly && !over) continue;
            boolean onLeave = !leaves.findOverlapping(g.getId(), List.of(GroomLeaveStatus.APPROVED), today, today).isEmpty();
            result.add(new GroomWorkloadResponse(g.getId(), g.getFullName(), g.getEmail(), g.isActive(), onLeave,
                    mine.stream().map(HorseBrief::from).toList(), covering.stream().map(HorseBrief::from).toList(),
                    all.size(), limit(), over));
        }
        result.sort(Comparator.comparing(GroomWorkloadResponse::overLimit).reversed()
                .thenComparing(GroomWorkloadResponse::total).thenComparing(GroomWorkloadResponse::groomName));
        return result;
    }

    static String managerLink() {
        return LINK_MANAGER;
    }
}
