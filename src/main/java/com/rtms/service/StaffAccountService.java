package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStaffRequest;
import com.rtms.dto.request.UpdateStaffRequest;
import com.rtms.dto.response.StaffCredentialResponse;
import com.rtms.dto.response.StaffResponse;
import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.StallRepository;
import com.rtms.repository.UserRepository;
import com.rtms.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Quản lý câu lạc bộ tạo và quản lý tài khoản nhân viên (HLV trưởng, bác sĩ thú y, người chăm ngựa).
 * Tài khoản mới dùng mật khẩu tạm và phải đổi mật khẩu ở lần đăng nhập đầu.
 */
@Service
@RequiredArgsConstructor
public class StaffAccountService {

    /** Các vai trò Quản lý được phép cấp qua chức năng này. */
    public static final Set<RoleCode> STAFF_ROLES =
            Set.of(RoleCode.HEAD_TRAINER, RoleCode.VETERINARIAN, RoleCode.GROOM);

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "@#$%&*!";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final StallRepository stallRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    /** Danh sách vai trò có thể chọn khi tạo tài khoản. */
    public List<Map<String, String>> roles() {
        return STAFF_ROLES.stream().sorted()
                .map(r -> Map.of("code", r.name(), "name", r.getDisplayName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<StaffResponse> list(RoleCode role, Boolean active, String search, int page, int size) {
        if (role != null) requireStaffRole(role);
        Set<RoleCode> roles = role == null ? STAFF_ROLES : Set.of(role);
        String pattern = search == null || search.isBlank() ? null
                : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(userRepository.searchAccounts(roles, active, pattern, pageable), StaffResponse::from);
    }

    @Transactional(readOnly = true)
    public StaffResponse get(Long id) {
        return StaffResponse.from(loadStaff(id));
    }

    @Transactional
    public StaffCredentialResponse create(AuthUser manager, CreateStaffRequest req) {
        Role role = loadRole(req.role());
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        String phone = normalizePhone(req.phone());
        String password = req.temporaryPassword() == null || req.temporaryPassword().isBlank()
                ? generatePassword() : req.temporaryPassword();
        checkPasswordBytes(password);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Email đã được sử dụng.");
        }
        if (phone != null && userRepository.existsByPhone(phone)) {
            throw ApiException.conflict("Số điện thoại đã được sử dụng.");
        }

        User staff = User.builder()
                .role(role)
                .fullName(req.fullName().trim())
                .email(email)
                .phone(phone)
                .passwordHash(passwordEncoder.encode(password))
                .active(true)
                .emailVerified(true)
                .mustChangePassword(true)
                .build();
        try {
            userRepository.saveAndFlush(staff);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("Email hoặc số điện thoại đã được sử dụng.");
        }
        audit(manager, "STAFF_CREATE", staff, "role=" + role.getCode());
        return new StaffCredentialResponse(StaffResponse.from(staff), password);
    }

    @Transactional
    public StaffResponse update(AuthUser manager, Long id, UpdateStaffRequest req) {
        User staff = loadStaff(id);
        Role newRole = loadRole(req.role());
        String phone = normalizePhone(req.phone());
        if (phone != null && !phone.equals(staff.getPhone()) && userRepository.existsByPhone(phone)) {
            throw ApiException.conflict("Số điện thoại đã được sử dụng.");
        }
        RoleCode oldRole = staff.getRole().getCode();
        if (oldRole == RoleCode.GROOM && newRole.getCode() != RoleCode.GROOM) {
            requireNoStalls(staff, "đổi vai trò");
        }

        staff.setFullName(req.fullName().trim());
        staff.setPhone(phone);
        staff.setRole(newRole);
        try {
            userRepository.saveAndFlush(staff);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("Số điện thoại đã được sử dụng.");
        }
        audit(manager, "STAFF_UPDATE", staff,
                oldRole == newRole.getCode() ? "info" : "role " + oldRole + " -> " + newRole.getCode());
        return StaffResponse.from(staff);
    }

    @Transactional
    public StaffResponse setActive(AuthUser manager, Long id, boolean active) {
        User staff = loadStaff(id);
        if (staff.isActive() == active) return StaffResponse.from(staff);
        if (!active && staff.getRole().getCode() == RoleCode.GROOM) {
            requireNoStalls(staff, "khoá tài khoản");
        }
        staff.setActive(active);
        if (active) {
            staff.setFailedLoginCount(0);
            staff.setLockedUntil(null);
        }
        userRepository.save(staff);
        audit(manager, active ? "STAFF_ACTIVATE" : "STAFF_DEACTIVATE", staff, null);
        return StaffResponse.from(staff);
    }

    @Transactional
    public StaffCredentialResponse resetPassword(AuthUser manager, Long id) {
        User staff = loadStaff(id);
        String password = generatePassword();
        staff.setPasswordHash(passwordEncoder.encode(password));
        staff.setMustChangePassword(true);
        staff.setFailedLoginCount(0);
        staff.setLockedUntil(null);
        userRepository.save(staff);
        audit(manager, "STAFF_RESET_PASSWORD", staff, null);
        return new StaffCredentialResponse(StaffResponse.from(staff), password);
    }

    private User loadStaff(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản nhân viên."));
        if (!STAFF_ROLES.contains(user.getRole().getCode())) {
            throw ApiException.notFound("Không tìm thấy tài khoản nhân viên.");
        }
        return user;
    }

    private Role loadRole(RoleCode code) {
        requireStaffRole(code);
        return roleRepository.findByCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Vai trò chưa được khởi tạo."));
    }

    private void requireStaffRole(RoleCode code) {
        if (!STAFF_ROLES.contains(code)) {
            throw ApiException.badRequest("Chỉ có thể cấp vai trò Huấn luyện viên trưởng, Bác sĩ thú y hoặc Người chăm ngựa.");
        }
    }

    private void requireNoStalls(User groom, String action) {
        long stalls = stallRepository.countByGroom_IdAndActiveTrue(groom.getId());
        if (stalls > 0) {
            throw ApiException.conflict("Người chăm ngựa đang phụ trách " + stalls
                    + " ô chuồng. Hãy giao các ô chuồng cho người khác trước khi " + action + ".");
        }
    }

    private void audit(AuthUser manager, String action, User staff, String details) {
        User actor = userRepository.getReferenceById(manager.id());
        auditLogService.log(actor, action, "User", staff.getId(),
                Objects.requireNonNullElse(details, "") + (details == null ? "" : "; ") + "email=" + staff.getEmail());
    }

    private static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String p = phone.trim();
        return p.startsWith("+84") ? "0" + p.substring(3) : p;
    }

    private static void checkPasswordBytes(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Mật khẩu không được vượt quá 72 byte UTF-8.");
        }
    }

    /** Mật khẩu tạm 12 ký tự, luôn có chữ hoa, chữ thường, số và ký tự đặc biệt. */
    static String generatePassword() {
        String all = UPPER + LOWER + DIGITS + SYMBOLS;
        char[] chars = new char[12];
        chars[0] = pick(UPPER);
        chars[1] = pick(LOWER);
        chars[2] = pick(DIGITS);
        chars[3] = pick(SYMBOLS);
        for (int i = 4; i < chars.length; i++) chars[i] = pick(all);
        for (int i = chars.length - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            char t = chars[i]; chars[i] = chars[j]; chars[j] = t;
        }
        return new String(chars);
    }

    private static char pick(String source) {
        return source.charAt(RANDOM.nextInt(source.length()));
    }
}
