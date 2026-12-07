package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.config.security.AccountRevocations;
import com.rtms.dto.request.ResetPasswordRequest;
import com.rtms.entity.PasswordResetCode;
import com.rtms.entity.User;
import com.rtms.exception.ApiException;
import com.rtms.repository.PasswordResetCodeRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * Quên mật khẩu (BR-04, màn hình Forgot Password): nhập email → nhập mã 6 số gửi qua email → đặt mật khẩu mới.
 * Mã hiệu lực 30 phút, dùng một lần, sai tối đa 5 lần. Không cho biết email có tồn tại hay không.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final int CODE_VALID_MINUTES = 30;
    static final String MSG_INVALID = "Mã không đúng hoặc đã hết hạn. Vui lòng yêu cầu mã mới.";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetCodeRepository codeRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final AccountRevocations accountRevocations;
    private final AppProperties props;

    /**
     * Gửi mã cho tài khoản đang hoạt động. Email không tồn tại, tài khoản bị khoá, gửi lại quá sớm
     * hoặc quá số lần trong ngày đều im lặng bỏ qua để không lộ thông tin tài khoản.
     */
    @Transactional
    public void requestCode(String rawEmail) {
        Optional<User> found = userRepository.findByEmailIgnoreCase(normalize(rawEmail)).filter(User::isActive);
        if (found.isEmpty()) return;
        User user = found.get();
        LocalDateTime now = LocalDateTime.now();

        Optional<PasswordResetCode> last = codeRepository.findFirstByUserOrderByIdDesc(user);
        if (last.isPresent() && Duration.between(last.get().getSentAt(), now).toSeconds()
                < props.verification().resendCooldownSeconds()) {
            return;
        }
        if (codeRepository.countByUserAndSentAtAfter(user, now.toLocalDate().atStartOfDay())
                >= props.verification().maxSendsPerDay()) {
            return;
        }

        codeRepository.findByUserAndUsedAtIsNull(user).forEach(c -> c.setUsedAt(now));
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        codeRepository.save(PasswordResetCode.builder().user(user).codeHash(passwordEncoder.encode(code))
                .expiresAt(now.plusMinutes(CODE_VALID_MINUTES)).sentAt(now).build());
        emailService.send(user.getEmail(), "Mã đặt lại mật khẩu RTMS",
                "Xin chào " + user.getFullName() + ",\n\n"
                        + "Mã đặt lại mật khẩu của bạn là: " + code + "\n"
                        + "Mã có hiệu lực trong " + CODE_VALID_MINUTES + " phút và chỉ dùng được một lần.\n\n"
                        + "Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này; mật khẩu hiện tại vẫn giữ nguyên.");
    }

    /** Bước 2: kiểm tra mã (không dùng mã). Nhập sai được tính vào số lần sai. */
    @Transactional(noRollbackFor = ApiException.class)
    public void verifyCode(String rawEmail, String code) {
        check(rawEmail, code, LocalDateTime.now());
    }

    /** Bước 3: đặt mật khẩu mới, mở khoá đăng nhập và đăng xuất mọi phiên cũ. */
    @Transactional(noRollbackFor = ApiException.class)
    public void reset(ResetPasswordRequest req) {
        if (!req.newPassword().equals(req.confirmPassword())) {
            throw ApiException.badRequest("Mật khẩu nhập lại không khớp.");
        }
        if (req.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Mật khẩu không được vượt quá 72 byte UTF-8.");
        }
        LocalDateTime now = LocalDateTime.now();
        PasswordResetCode rc = check(req.email(), req.code(), now);
        User user = rc.getUser();
        rc.setUsedAt(now);
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setMustChangePassword(false);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        user.setTokensValidAfter(now.truncatedTo(ChronoUnit.MILLIS));
        accountRevocations.revokeAll(user.getId(), user.getTokensValidAfter());
        auditLogService.log(user, "PASSWORD_RESET", "users", user.getId(), "Đặt lại mật khẩu qua email");
    }

    private PasswordResetCode check(String rawEmail, String code, LocalDateTime now) {
        User user = userRepository.findByEmailIgnoreCase(normalize(rawEmail)).filter(User::isActive)
                .orElseThrow(() -> ApiException.badRequest(MSG_INVALID));
        PasswordResetCode rc = codeRepository.findFirstByUserAndUsedAtIsNullOrderByIdDesc(user)
                .orElseThrow(() -> ApiException.badRequest(MSG_INVALID));
        int maxAttempts = props.verification().maxWrongAttempts();
        if (rc.getExpiresAt().isBefore(now) || rc.getAttempts() >= maxAttempts) {
            throw ApiException.badRequest(MSG_INVALID);
        }
        if (!passwordEncoder.matches(code.trim(), rc.getCodeHash())) {
            rc.setAttempts(rc.getAttempts() + 1);
            codeRepository.save(rc);
            int left = maxAttempts - rc.getAttempts();
            throw ApiException.badRequest(left > 0 ? "Mã không đúng. Bạn còn " + left + " lần thử."
                    : "Bạn đã nhập sai quá " + maxAttempts + " lần. Vui lòng yêu cầu mã mới.");
        }
        return rc;
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
