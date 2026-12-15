package com.rtms.service;

import com.rtms.config.security.AccountRevocations;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStaffAccountRequest;
import com.rtms.dto.request.UpdateStaffAccountRequest;
import com.rtms.dto.response.CreatedStaffAccountResponse;
import com.rtms.dto.response.HandoverPreviewResponse;
import com.rtms.dto.response.StaffAccountResponse;
import com.rtms.entity.Horse;
import com.rtms.entity.Stall;
import com.rtms.entity.StaffProfile;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StaffProfileRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Club Manager quản lý tài khoản (BR-02, BR-36..40, UC-43, UC-45): tạo nhân viên với mật khẩu tạm, sửa thông tin,
 * đặt lại mật khẩu, vô hiệu hoá kèm bàn giao việc, kích hoạt lại. Không xoá cứng tài khoản.
 * Tài khoản chủ ngựa chỉ được xem, vô hiệu hoá và kích hoạt lại.
 */
@Service
@RequiredArgsConstructor
public class StaffAccountService {

    static final String ENTITY = "users";
    private static final String LINK = "/dashboard";
    private static final Set<RoleCode> HANDOVER_ROLES =
            EnumSet.of(RoleCode.GROOM, RoleCode.HEAD_TRAINER, RoleCode.VETERINARIAN);

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "@#$%&*!?";
    private static final int TEMP_PASSWORD_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final StaffProfileRepository staffProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final StallService stallService;
    private final com.rtms.config.AppProperties appProperties;
    private final HorseService horseService;
    private final CareTaskService careTaskService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final AccountRevocations accountRevocations;
    private final ResponsibleStaffService responsibleStaff;
    private final VetShiftService vetShifts;

    // ---------- Xem ----------

    /** Vai trò Club Manager được cấp khi tạo tài khoản (mọi vai trò trừ chủ ngựa), cho dropdown của FE. */
    public List<Map<String, String>> creatableRoles() {
        return Arrays.stream(RoleCode.values()).filter(r -> r != RoleCode.HORSE_OWNER)
                .map(r -> Map.of("code", r.name(), "name", r.getDisplayName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<StaffAccountResponse> search(RoleCode role, Boolean active, String q, int page, int size) {
        return search(role, active, q, null, page, size);
    }

    /** group "managers": quản lý; "staff": HLV, bác sĩ, Groom; "owners": chủ ngựa; vai trò cụ thể thì lọc thêm. */
    @Transactional(readOnly = true)
    public PageResponse<StaffAccountResponse> search(RoleCode role, Boolean active, String q, String group,
                                                     int page, int size) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        java.util.Set<RoleCode> roles = java.util.EnumSet.allOf(RoleCode.class);
        if ("staff".equalsIgnoreCase(group)) roles.removeAll(java.util.EnumSet.of(RoleCode.HORSE_OWNER, RoleCode.CLUB_MANAGER));
        else if ("managers".equalsIgnoreCase(group)) roles = java.util.EnumSet.of(RoleCode.CLUB_MANAGER);
        else if ("owners".equalsIgnoreCase(group)) roles = java.util.EnumSet.of(RoleCode.HORSE_OWNER);
        else if (group != null && !group.isBlank()) throw ApiException.badRequest("Nhóm tài khoản không hợp lệ.");
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by("fullName").and(Sort.by("id")));
        Page<User> result;
        if (role != null && !roles.contains(role)) {
            result = Page.empty(pageable); // vai trò không thuộc nhóm đang xem
        } else {
            result = userRepository.searchAccounts(role != null ? java.util.EnumSet.of(role) : roles, active, like,
                    hiddenAccount(), pageable);
        }
        Map<Long, StaffProfile> profiles = staffProfileRepository
                .findAllById(result.getContent().stream().map(User::getId).toList()).stream()
                .collect(Collectors.toMap(StaffProfile::getUserId, Function.identity()));
        return PageResponse.of(result, u -> StaffAccountResponse.from(u, profiles.get(u.getId())));
    }

    @Transactional(readOnly = true)
    public StaffAccountResponse get(Long id) {
        User u = load(id);
        return StaffAccountResponse.from(u, profileOf(u));
    }

    // ---------- Tạo, sửa ----------

    @Transactional
    public CreatedStaffAccountResponse create(CreateStaffAccountRequest req, AuthUser actor) {
        if (req.role() == RoleCode.HORSE_OWNER) {
            throw ApiException.badRequest("Chủ ngựa tự đăng ký tài khoản, quản lý không tạo tài khoản chủ ngựa ở đây.");
        }
        String email = normalizeEmail(req.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Email " + email + " đã được dùng cho tài khoản khác.");
        }
        if (userRepository.existsByPhone(req.phone())) {
            throw ApiException.conflict("Số điện thoại " + req.phone() + " đã được dùng cho tài khoản khác.");
        }
        String license = checkLicense(req.role(), req.licenseNumber(), null);

        String temp = temporaryPassword();
        User user = userRepository.save(User.builder()
                .role(roleRepository.findByCode(req.role()).orElseThrow())
                .fullName(req.fullName().trim())
                .email(email)
                .phone(req.phone())
                .passwordHash(passwordEncoder.encode(temp))
                .active(true)
                .emailVerified(true)
                .mustChangePassword(true)
                .build());
        StaffProfile profile = staffProfileRepository.save(StaffProfile.builder().user(user)
                .licenseNumber(license).specialty(blankToNull(req.specialty()))
                .experienceYears(req.experienceYears()).hiredDate(req.hiredDate()).build());
        auditLogService.log(actorOf(actor), "ACCOUNT_CREATE", ENTITY, user.getId(),
                "Tạo tài khoản " + req.role().getDisplayName() + ": " + user.getFullName() + " (" + email + ")");
        return new CreatedStaffAccountResponse(StaffAccountResponse.from(user, profile), temp);
    }

    @Transactional
    public StaffAccountResponse update(Long id, UpdateStaffAccountRequest req, AuthUser actor) {
        User user = load(id);
        RoleCode role = user.getRole().getCode();
        if (role == RoleCode.HORSE_OWNER) {
            throw ApiException.badRequest("Tài khoản chủ ngựa chỉ được xem, vô hiệu hoá hoặc kích hoạt lại.");
        }
        String email = normalizeEmail(req.email());
        if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw ApiException.conflict("Email " + email + " đã được dùng cho tài khoản khác.");
        }
        if (userRepository.existsByPhoneAndIdNot(req.phone(), id)) {
            throw ApiException.conflict("Số điện thoại " + req.phone() + " đã được dùng cho tài khoản khác.");
        }
        String license = checkLicense(role, req.licenseNumber(), id);

        StaffProfile profile = profileOf(user);
        if (profile == null) profile = StaffProfile.builder().user(user).build();
        String before = describe(user, profile);
        user.setFullName(req.fullName().trim());
        user.setEmail(email);
        user.setPhone(req.phone());
        profile.setLicenseNumber(license);
        profile.setSpecialty(blankToNull(req.specialty()));
        profile.setExperienceYears(req.experienceYears());
        profile.setHiredDate(req.hiredDate());
        profile = staffProfileRepository.save(profile);
        String after = describe(user, profile);
        if (!before.equals(after)) {
            auditLogService.log(actorOf(actor), "ACCOUNT_UPDATE", ENTITY, id, before + " -> " + after);
        }
        return StaffAccountResponse.from(user, profile);
    }

    // ---------- Mật khẩu ----------

    /** Mật khẩu tạm mới, buộc đổi khi đăng nhập, mở khoá đăng nhập và huỷ mọi token đang có. */
    @Transactional
    public CreatedStaffAccountResponse resetPassword(Long id, AuthUser actor) {
        User user = load(id);
        if (user.getId().equals(actor.id())) {
            throw ApiException.badRequest("Bạn không thể tự đặt lại mật khẩu của mình ở đây. Hãy dùng chức năng đổi mật khẩu.");
        }
        if (user.getRole().getCode() == RoleCode.HORSE_OWNER) {
            throw ApiException.badRequest("Tài khoản chủ ngựa chỉ được xem, vô hiệu hoá hoặc kích hoạt lại.");
        }
        if (!user.isActive()) {
            throw ApiException.conflict("Tài khoản đang bị vô hiệu hoá. Hãy kích hoạt lại trước khi đặt lại mật khẩu.");
        }
        String temp = temporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(temp));
        user.setMustChangePassword(true);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        user.setTokensValidAfter(nowMillis());
        accountRevocations.revokeAll(user.getId(), user.getTokensValidAfter());
        auditLogService.log(actorOf(actor), "ACCOUNT_RESET_PASSWORD", ENTITY, id,
                "Đặt lại mật khẩu tạm cho " + user.getFullName() + " (" + user.getEmail() + ")");
        return new CreatedStaffAccountResponse(StaffAccountResponse.from(user, profileOf(user)), temp);
    }

    // ---------- Vô hiệu hoá, bàn giao ----------

    @Transactional(readOnly = true)
    public HandoverPreviewResponse handoverPreview(Long id, AuthUser actor) {
        User user = load(id);
        Work work = workOf(user);
        List<HandoverPreviewResponse.Candidate> candidates = HANDOVER_ROLES.contains(user.getRole().getCode())
                ? userRepository.findByRole_CodeAndActiveTrue(user.getRole().getCode()).stream()
                .filter(u -> !u.getId().equals(id))
                .sorted(Comparator.comparing(User::getFullName))
                .map(u -> new HandoverPreviewResponse.Candidate(u.getId(), u.getFullName(), u.getEmail()))
                .toList()
                : List.of();
        return new HandoverPreviewResponse(id, user.getRole().getCode().name(),
                work.stalls.stream().map(Stall::getCode).toList(), work.pendingTasks,
                work.trainerHorses.stream().map(Horse::getName).toList(), work.activePlans,
                work.vetHorses.stream().map(Horse::getName).toList(),
                work.ownerHorses, work.hasWork(), blockers(user, actor, work), candidates);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StaffAccountResponse deactivate(Long id, Long handoverToUserId, AuthUser actor) {
        User user = load(id);
        if (!user.isActive()) throw ApiException.conflict("Tài khoản đã bị vô hiệu hoá.");
        Work work = workOf(user);
        List<String> blockers = blockers(user, actor, work);
        if (!blockers.isEmpty()) throw ApiException.conflict(blockers.get(0));

        String handover = "";
        if (work.hasWork()) {
            if (handoverToUserId == null) {
                throw ApiException.badRequest(user.getFullName() + " còn việc đang phụ trách ("
                        + work.summary() + "). Vui lòng chọn người nhận bàn giao.");
            }
            User target = handoverTarget(user, handoverToUserId);
            int stalls = stallService.handOverStalls(user.getId(), target);
            int tasks = careTaskService.handOverPending(user.getId(), target, LocalDate.now());
            int trainerHorses = horseService.handOverTrainer(user.getId(), target);
            int vetHorses = horseService.handOverVet(user.getId(), target);
            int plans = responsibleStaff.handOverPlans(user.getId(), target); // BR-39: giáo án đang chạy
            String moved = summary(stalls, tasks, trainerHorses, plans, vetHorses);
            handover = "; bàn giao cho " + target.getFullName() + ": " + moved;
            notificationService.notify(target, "Bạn được bàn giao việc",
                    "Bạn nhận lại từ " + user.getFullName() + ": " + moved + ".", LINK);
        }

        LocalDateTime now = nowMillis();
        if (user.getRole().getCode() == RoleCode.VETERINARIAN) vetShifts.notifyVetUnavailable(user);
        user.setActive(false);
        user.setTokensValidAfter(now);
        accountRevocations.revokeAll(user.getId(), now);
        StaffProfile profile = profileOf(user);
        if (profile != null) profile.setDeactivatedAt(now);
        auditLogService.log(actorOf(actor), "ACCOUNT_DEACTIVATE", ENTITY, id,
                "Vô hiệu hoá " + user.getFullName() + " (" + user.getEmail() + ")" + handover);
        return StaffAccountResponse.from(user, profile);
    }

    /** Kích hoạt lại; việc đã bàn giao không tự quay về. */
    @Transactional
    public StaffAccountResponse reactivate(Long id, AuthUser actor) {
        User user = load(id);
        if (user.isActive()) throw ApiException.conflict("Tài khoản đang hoạt động.");
        user.setActive(true);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        StaffProfile profile = profileOf(user);
        if (profile != null) profile.setDeactivatedAt(null);
        auditLogService.log(actorOf(actor), "ACCOUNT_REACTIVATE", ENTITY, id,
                "Kích hoạt lại " + user.getFullName() + " (" + user.getEmail() + ")");
        return StaffAccountResponse.from(user, profile);
    }

    // ---------- Hỗ trợ ----------

    /** Việc đang phụ trách của một tài khoản. */
    private record Work(List<Stall> stalls, int pendingTasks, List<Horse> trainerHorses, int activePlans,
                        List<Horse> vetHorses, long ownerHorses) {

        boolean hasWork() {
            return !stalls.isEmpty() || pendingTasks > 0 || !trainerHorses.isEmpty() || activePlans > 0
                    || !vetHorses.isEmpty();
        }

        String summary() {
            return StaffAccountService.summary(stalls.size(), pendingTasks, trainerHorses.size(), activePlans,
                    vetHorses.size());
        }
    }

    private static String summary(int stalls, int tasks, int trainerHorses, int plans, int vetHorses) {
        List<String> parts = new ArrayList<>();
        if (stalls > 0) parts.add(stalls + " ô chuồng");
        if (tasks > 0) parts.add(tasks + " việc chăm sóc chưa làm");
        if (trainerHorses > 0) parts.add(trainerHorses + " ngựa huấn luyện");
        if (plans > 0) parts.add(plans + " giáo án đang chạy");
        if (vetHorses > 0) parts.add(vetHorses + " ngựa theo dõi sức khoẻ");
        return parts.isEmpty() ? "không có việc" : String.join(", ", parts);
    }

    private Work workOf(User user) {
        Long id = user.getId();
        return switch (user.getRole().getCode()) {
            case GROOM -> new Work(stallService.stallsOfGroom(id),
                    careTaskService.pendingOfGroomFrom(id, LocalDate.now()).size(), List.of(), 0, List.of(), 0);
            case HEAD_TRAINER -> new Work(List.of(), 0, horseService.horsesOfTrainer(id),
                    responsibleStaff.activePlansOf(id), List.of(), 0);
            case VETERINARIAN -> new Work(List.of(), 0, List.of(), 0, horseService.horsesOfVet(id), 0);
            case HORSE_OWNER -> new Work(List.of(), 0, List.of(), 0, List.of(), horseService.countOwnerHorsesInCare(id));
            case CLUB_MANAGER -> new Work(List.of(), 0, List.of(), 0, List.of(), 0);
        };
    }

    /** Lý do không thể vô hiệu hoá (không tính việc cần bàn giao). */
    private List<String> blockers(User user, AuthUser actor, Work work) {
        List<String> list = new ArrayList<>();
        if (user.getId().equals(actor.id())) list.add("Bạn không thể tự vô hiệu hoá tài khoản của mình.");
        if (user.getRole().getCode() == RoleCode.GROOM && user.isActive()) {
            list.addAll(GroomAssignmentService.handoverBlockers(user.getId()));
        }
        if (user.getRole().getCode() == RoleCode.CLUB_MANAGER && user.isActive()
                && userRepository.countByRole_CodeAndActiveTrue(RoleCode.CLUB_MANAGER) <= 1) {
            list.add("Phải còn ít nhất một Club Manager đang hoạt động.");
        }
        if (work.ownerHorses > 0) {
            list.add("Chủ ngựa còn " + work.ownerHorses
                    + " ngựa đang ở trung tâm hoặc chờ nhập chuồng. Hãy xử lý ngựa trước khi vô hiệu hoá.");
        }
        return list;
    }

    private User handoverTarget(User from, Long targetId) {
        if (from.getId().equals(targetId)) {
            throw ApiException.badRequest("Người nhận bàn giao phải là người khác.");
        }
        User target = userRepository.findById(targetId)
                .orElseThrow(() -> ApiException.badRequest("Không tìm thấy người nhận bàn giao."));
        RoleCode role = from.getRole().getCode();
        if (!target.isActive() || target.getRole().getCode() != role) {
            throw ApiException.badRequest(target.getFullName() + " không phải " + role.getDisplayName().toLowerCase(Locale.ROOT)
                    + " đang làm việc.");
        }
        return target;
    }

    private String checkLicense(RoleCode role, String raw, Long userId) {
        String license = blankToNull(raw);
        if (role == RoleCode.VETERINARIAN && license == null) {
            throw ApiException.badRequest("Vui lòng nhập số chứng chỉ hành nghề thú y.");
        }
        if (license != null && (userId == null ? staffProfileRepository.existsByLicenseNumberIgnoreCase(license)
                : staffProfileRepository.existsByLicenseNumberIgnoreCaseAndUserIdNot(license, userId))) {
            throw ApiException.conflict("Số chứng chỉ hành nghề " + license + " đã được dùng cho tài khoản khác.");
        }
        return license;
    }

    private static String describe(User u, StaffProfile p) {
        return u.getFullName() + ", " + u.getEmail() + ", " + u.getPhone()
                + (p.getLicenseNumber() == null ? "" : ", CCHN " + p.getLicenseNumber())
                + (p.getSpecialty() == null ? "" : ", " + p.getSpecialty())
                + (p.getExperienceYears() == null ? "" : ", " + p.getExperienceYears() + " năm")
                + (p.getHiredDate() == null ? "" : ", vào làm " + CareAccess.date(p.getHiredDate()));
    }

    /** Quản lý gốc (ADMIN_EMAIL) không hiện trong danh sách nhân sự; vẫn đăng nhập và làm việc bình thường. */
    private String hiddenAccount() {
        String email = appProperties.seed() == null ? null : appProperties.seed().adminEmail();
        return email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private User load(Long id) {
        return userRepository.findById(id).orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản."));
    }

    private StaffProfile profileOf(User u) {
        return staffProfileRepository.findById(u.getId()).orElse(null);
    }

    private User actorOf(AuthUser actor) {
        return userRepository.getReferenceById(actor.id());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static LocalDateTime nowMillis() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
    }

    /** 12 ký tự, đủ chữ hoa, chữ thường, số và ký tự đặc biệt; bỏ các ký tự dễ nhầm (O/0, l/1, I). */
    static String temporaryPassword() {
        String all = UPPER + LOWER + DIGITS + SPECIAL;
        List<Character> chars = new ArrayList<>();
        for (String set : List.of(UPPER, LOWER, DIGITS, SPECIAL)) chars.add(set.charAt(RANDOM.nextInt(set.length())));
        while (chars.size() < TEMP_PASSWORD_LENGTH) chars.add(all.charAt(RANDOM.nextInt(all.length())));
        Collections.shuffle(chars, RANDOM);
        StringBuilder sb = new StringBuilder();
        chars.forEach(sb::append);
        return sb.toString();
    }
}
