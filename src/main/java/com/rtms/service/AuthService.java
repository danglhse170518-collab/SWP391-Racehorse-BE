package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.config.security.AuthUser;
import com.rtms.config.security.JwtService;
import com.rtms.config.security.TokenBlacklist;
import com.rtms.dto.request.ChangePasswordRequest;
import com.rtms.dto.request.LoginRequest;
import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.dto.response.LoginResponse;
import com.rtms.dto.response.UserInfo;
import com.rtms.entity.OwnerProfile;
import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    /** Same message for wrong email and wrong password (SRS BR: do not reveal which one). */
    public static final String MSG_BAD_CREDENTIALS = "Email hoặc mật khẩu không đúng.";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OwnerProfileRepository ownerProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenBlacklist blacklist;
    private final AppProperties props;

    /** Used to spend the same BCrypt time when the email does not exist. */
    private String dummyHash;

    private String dummyHash() {
        if (dummyHash == null) dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        return dummyHash;
    }

    // Failed-attempt counters must be saved even though the call ends with an error.
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        LocalDateTime now = LocalDateTime.now();

        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) {
            passwordEncoder.matches(req.password(), dummyHash());
            throw new ApiException(HttpStatus.UNAUTHORIZED, MSG_BAD_CREDENTIALS);
        }

        if (user.isLocked(now)) {
            throw lockedError(user, now);
        }

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            registerFailure(user, now);
            if (user.isLocked(now)) throw lockedError(user, now);
            throw new ApiException(HttpStatus.UNAUTHORIZED, MSG_BAD_CREDENTIALS);
        }

        // Password is correct from here on: it is safe to tell the real reason.
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị vô hiệu hoá. Vui lòng liên hệ Quản lý câu lạc bộ.");
        }
        if (user.getRole().getCode() == RoleCode.HORSE_OWNER && !user.isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Email chưa được xác minh. Vui lòng nhập mã xác minh đã gửi tới email của bạn.");
        }

        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        return buildResponse(user);
    }

    @Transactional
    public LoginResponse register(RegisterOwnerRequest request) {
        if (!props.registration().enabled()) {
            throw ApiException.forbidden("Đăng ký tài khoản hiện đang tắt.");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw ApiException.badRequest("Mật khẩu nhập lại không khớp.");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Mật khẩu không được vượt quá 72 byte UTF-8.");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String phone = request.phone().trim();
        if (phone.startsWith("+84")) phone = "0" + phone.substring(3);
        if (userRepository.existsByEmailIgnoreCase(email) || userRepository.existsByPhone(phone)) {
            throw ApiException.conflict("Email hoặc số điện thoại đã được sử dụng.");
        }
        Role ownerRole = roleRepository.findByCode(RoleCode.HORSE_OWNER)
                .orElseThrow(() -> ApiException.badRequest("Vai trò chủ ngựa chưa được khởi tạo."));
        User owner = User.builder()
                .role(ownerRole)
                .fullName(request.fullName().trim())
                .email(email)
                .phone(phone)
                .passwordHash(passwordEncoder.encode(request.password()))
                .active(true)
                .emailVerified(true)
                .mustChangePassword(false)
                .build();
        try {
            userRepository.saveAndFlush(owner);
            ownerProfileRepository.saveAndFlush(OwnerProfile.builder().user(owner).build());
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("Email hoặc số điện thoại đã được sử dụng.");
        }
        return buildResponse(owner);
    }

    public void logout(AuthUser principal) {
        blacklist.revoke(principal.tokenId(), principal.tokenExpiresAt());
    }

    @Transactional(readOnly = true)
    public UserInfo me(AuthUser principal) {
        return UserInfo.from(loadActive(principal));
    }

    @Transactional
    public LoginResponse changePassword(AuthUser principal, ChangePasswordRequest req) {
        User user = loadActive(principal);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng.");
        }
        if (!req.newPassword().equals(req.confirmPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu nhập lại không khớp.");
        }
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setMustChangePassword(false);
        userRepository.save(user);

        // The old token still carries the "must change password" flag: discard it and issue a new one.
        blacklist.revoke(principal.tokenId(), principal.tokenExpiresAt());
        return buildResponse(user);
    }

    private User loadActive(AuthUser principal) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."));
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị vô hiệu hoá. Vui lòng liên hệ Quản lý câu lạc bộ.");
        }
        return user;
    }

    private void registerFailure(User user, LocalDateTime now) {
        int failures = user.getFailedLoginCount() + 1;
        if (failures >= props.security().maxFailedAttempts()) {
            user.setLockedUntil(now.plusMinutes(props.security().lockMinutes()));
            failures = 0;
        }
        user.setFailedLoginCount(failures);
        userRepository.save(user);
    }

    private ApiException lockedError(User user, LocalDateTime now) {
        long seconds = Math.max(1, Duration.between(now, user.getLockedUntil()).toSeconds());
        long minutes = (seconds + 59) / 60;
        return new ApiException(HttpStatus.LOCKED,
                "Bạn đã nhập sai quá " + props.security().maxFailedAttempts()
                        + " lần. Vui lòng thử lại sau " + minutes + " phút.");
    }

    private LoginResponse buildResponse(User user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new LoginResponse(token.value(), "Bearer", token.expiresAt(),
                user.isMustChangePassword(), UserInfo.from(user));
    }
}
