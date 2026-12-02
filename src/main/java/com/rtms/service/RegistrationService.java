package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.dto.request.RegisterRequest;
import com.rtms.exception.ApiException;
import com.rtms.repository.EmailVerificationRepository;
import com.rtms.repository.OwnerProfileRepository;
import com.rtms.repository.RoleRepository;
import com.rtms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Flow 01 – bước 1, 2: chủ ngựa tự đăng ký và xác minh email (BR-52). Người làm: BE1.
 * Cấu hình nằm ở app.verification trong application.yml (props.verification()).
 */
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OwnerProfileRepository ownerProfileRepository;
    private final EmailVerificationRepository verificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AppProperties props;

    /**
     * TODO BE1:
     * - password và confirmPassword phải giống nhau, nếu không: "Mật khẩu nhập lại không khớp."
     * - email đã có (không phân biệt hoa thường) → conflict "Email này đã được sử dụng."
     * - tạo User role HORSE_OWNER, emailVerified = false, active = true, mật khẩu BCrypt
     * - tạo OwnerProfile rỗng gắn với user
     * - sinh mã 6 số, lưu EmailVerification (hết hạn sau codeValidHours), gửi qua emailService
     */
    @Transactional
    public void register(RegisterRequest req) {
        throw ApiException.todo("BE1", "Đăng ký chủ ngựa");
    }

    /**
     * TODO BE1:
     * - không có tài khoản chờ xác minh → "Không tìm thấy tài khoản chờ xác minh với email này."
     * - đã xác minh → conflict "Email đã được xác minh. Bạn có thể đăng nhập."
     * - mã hết hạn → "Mã xác minh đã hết hạn. Vui lòng gửi lại mã mới."
     * - sai mã: tăng số lần sai; sai quá maxWrongAttempts thì bắt gửi lại mã mới
     * - đúng: user.emailVerified = true
     */
    @Transactional
    public void verify(String rawEmail, String code) {
        throw ApiException.todo("BE1", "Xác minh email");
    }

    /** TODO BE1: gửi lại mã mới sau resendCooldownSeconds, tối đa maxSendsPerDay lần/ngày. */
    @Transactional
    public void resend(String rawEmail) {
        throw ApiException.todo("BE1", "Gửi lại mã xác minh");
    }

    /** TODO BE1: 03:00 hằng ngày xoá chủ ngựa chưa xác minh quá unverifiedRetentionDays ngày. */
    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void deleteExpiredUnverifiedOwners() {
        // chưa làm – để trống cho job không báo lỗi mỗi đêm
    }
}
