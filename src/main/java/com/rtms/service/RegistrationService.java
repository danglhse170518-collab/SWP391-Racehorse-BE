package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.entity.EmailVerification;
import com.rtms.entity.OwnerProfile;
import com.rtms.entity.Role;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import com.rtms.exception.ApiException;
import com.rtms.repository.EmailVerificationRepository;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;

/** Đăng ký chủ ngựa và xác minh email (UC-01, UC-02, BR-52). */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final EmailVerificationRepository verificationRepository;
    private final OwnerProfileRepository ownerProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final AppProperties props;

    @Transactional
    public void register(RegisterOwnerRequest req) {
        String email = normalize(req.email());
        if (!req.password().equals(req.confirmPassword())) {
            throw ApiException.badRequest("Mật khẩu nhập lại không khớp.");
        }
        if (req.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Mật khẩu không được vượt quá 72 byte UTF-8.");
        }
        String phone = req.phone().trim();
        if (phone.startsWith("+84")) phone = "0" + phone.substring(3);
        if (userRepository.existsByEmailIgnoreCase(email) || userRepository.existsByPhone(phone)) {
            throw ApiException.conflict("Email hoặc số điện thoại đã được sử dụng.");
        }
        Role ownerRole = roleRepository.findByCode(RoleCode.HORSE_OWNER).orElseThrow();
        User user;
        try {
            user = userRepository.saveAndFlush(User.builder()
                .role(ownerRole)
                .fullName(req.fullName().trim())
                .email(email)
                .phone(phone)
                .passwordHash(passwordEncoder.encode(req.password()))
                .active(true)
                .emailVerified(false)
                .mustChangePassword(false)
                .build());
            ownerProfileRepository.saveAndFlush(OwnerProfile.builder().user(user).build());
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("Email hoặc số điện thoại đã được sử dụng.");
        }
        auditLogService.log(user, "OWNER_SIGN_UP", "users", user.getId(), email);
        sendNewCode(user, null, LocalDateTime.now());
    }

    // Số lần nhập sai phải được lưu dù kết quả là lỗi.
    @Transactional(noRollbackFor = ApiException.class)
    public void verify(String rawEmail, String code) {
        User user = findPendingOwner(rawEmail);
        EmailVerification ev = verificationRepository.findByUser(user)
                .orElseThrow(() -> ApiException.badRequest("Mã xác minh không đúng. Vui lòng gửi lại mã mới."));
        LocalDateTime now = LocalDateTime.now();
        int maxAttempts = props.verification().maxWrongAttempts();

        if (ev.getAttempts() >= maxAttempts) {
            throw ApiException.badRequest("Bạn đã nhập sai quá " + maxAttempts + " lần. Vui lòng gửi lại mã mới.");
        }
        if (ev.getExpiresAt().isBefore(now)) {
            throw ApiException.badRequest("Mã xác minh đã hết hạn. Vui lòng gửi lại mã mới.");
        }
        if (!passwordEncoder.matches(code.trim(), ev.getCodeHash())) {
            ev.setAttempts(ev.getAttempts() + 1);
            verificationRepository.save(ev);
            throw ApiException.badRequest("Mã xác minh không đúng.");
        }

        ev.setVerifiedAt(now);
        user.setEmailVerified(true);
        userRepository.save(user);
        verificationRepository.save(ev);
    }

    @Transactional
    public void resend(String rawEmail) {
        User user = findPendingOwner(rawEmail);
        EmailVerification ev = verificationRepository.findByUser(user).orElse(null);
        LocalDateTime now = LocalDateTime.now();

        if (ev != null) {
            long waited = Duration.between(ev.getSentAt(), now).toSeconds();
            int cooldown = props.verification().resendCooldownSeconds();
            if (waited < cooldown) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Vui lòng đợi " + (cooldown - waited) + " giây trước khi gửi lại mã.");
            }
            boolean sameDay = ev.getSentAt().toLocalDate().equals(now.toLocalDate());
            if (sameDay && ev.getResendCount() >= props.verification().maxSendsPerDay()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đã gửi mã quá " + props.verification().maxSendsPerDay()
                                + " lần hôm nay. Vui lòng thử lại vào ngày mai.");
            }
        }
        sendNewCode(user, ev, now);
    }

    /** BR-52: xoá tài khoản chủ ngựa chưa xác minh sau 7 ngày (chỉ khi chưa có hồ sơ ngựa). Chạy 03:00 mỗi ngày. */
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredUnverifiedOwners() {
        LocalDateTime before = LocalDateTime.now().minusDays(props.verification().unverifiedRetentionDays());
        for (User u : userRepository.findUnverifiedOwnersCreatedBefore(before)) {
            verificationRepository.deleteByUser(u);
            userRepository.delete(u);
            log.info("Đã xoá tài khoản chủ ngựa chưa xác minh: {}", u.getEmail());
        }
    }

    private void sendNewCode(User user, EmailVerification ev, LocalDateTime now) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        if (ev == null) {
            ev = EmailVerification.builder().user(user).build();
        }
        boolean sameDay = ev.getSentAt() != null && ev.getSentAt().toLocalDate().equals(now.toLocalDate());
        ev.setResendCount(sameDay ? ev.getResendCount() + 1 : 1);
        ev.setCodeHash(passwordEncoder.encode(code));
        ev.setExpiresAt(now.plusHours(props.verification().codeValidHours()));
        ev.setAttempts(0);
        ev.setSentAt(now);
        verificationRepository.save(ev);

        emailService.send(user.getEmail(), "Mã xác minh tài khoản RTMS",
                "Xin chào " + user.getFullName() + ",\n\n"
                        + "Mã xác minh email của bạn là: " + code + "\n"
                        + "Mã có hiệu lực trong " + props.verification().codeValidHours() + " giờ.\n\n"
                        + "Nếu bạn không đăng ký tài khoản RTMS, hãy bỏ qua email này.");
    }

    private User findPendingOwner(String rawEmail) {
        User user = userRepository.findByEmailIgnoreCase(normalize(rawEmail))
                .filter(u -> u.getRole().getCode() == RoleCode.HORSE_OWNER)
                .orElseThrow(() -> ApiException.badRequest("Không tìm thấy tài khoản chờ xác minh với email này."));
        if (user.isEmailVerified()) {
            throw ApiException.conflict("Email đã được xác minh. Bạn có thể đăng nhập.");
        }
        return user;
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
