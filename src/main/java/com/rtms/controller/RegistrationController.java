package com.rtms.controller;

import com.rtms.dto.request.ForgotPasswordRequest;
import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.dto.request.ResendCodeRequest;
import com.rtms.dto.request.ResetPasswordRequest;
import com.rtms.dto.request.VerifyResetCodeRequest;
import com.rtms.dto.request.VerifyEmailRequest;
import com.rtms.dto.response.MessageResponse;
import com.rtms.service.PasswordResetService;
import com.rtms.service.RegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Đăng ký chủ ngựa, xác minh email (UC-01, UC-02, BR-52) và quên mật khẩu (BR-04): không cần đăng nhập. */
@Tag(name = "Đăng ký, xác minh email, quên mật khẩu")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;
    private final PasswordResetService passwordResetService;

    @Operation(summary = "Đăng ký chủ ngựa; gửi mã xác minh 6 số tới email (chưa đăng nhập được cho tới khi xác minh)")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageResponse register(@Valid @RequestBody RegisterOwnerRequest request) {
        registrationService.register(request);
        return new MessageResponse("Đăng ký thành công. Vui lòng nhập mã xác minh đã gửi tới email của bạn.");
    }

    @Operation(summary = "Xác minh email bằng mã 6 số (hết hạn sau 24 giờ, sai tối đa 5 lần)")
    @PostMapping("/verify-email")
    public MessageResponse verify(@Valid @RequestBody VerifyEmailRequest request) {
        registrationService.verify(request.email(), request.code());
        return new MessageResponse("Xác minh email thành công. Bạn có thể đăng nhập.");
    }

    @Operation(summary = "Gửi lại mã xác minh (sau 60 giây, tối đa 5 lần mỗi ngày)")
    @PostMapping("/resend-code")
    public MessageResponse resend(@Valid @RequestBody ResendCodeRequest request) {
        registrationService.resend(request.email());
        return new MessageResponse("Đã gửi lại mã xác minh. Vui lòng kiểm tra email.");
    }

    @Operation(summary = "Quên mật khẩu bước 1: gửi mã 6 số tới email (luôn trả cùng một câu, kể cả email không tồn tại)")
    @PostMapping("/forgot-password")
    public MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestCode(request.email());
        return new MessageResponse("Nếu email đã đăng ký, mã đặt lại mật khẩu đã được gửi. Mã có hiệu lực 30 phút.");
    }

    @Operation(summary = "Quên mật khẩu bước 2: kiểm tra mã trước khi nhập mật khẩu mới (sai tối đa 5 lần)")
    @PostMapping("/verify-reset-code")
    public MessageResponse verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request) {
        passwordResetService.verifyCode(request.email(), request.code());
        return new MessageResponse("Mã hợp lệ. Vui lòng nhập mật khẩu mới.");
    }

    @Operation(summary = "Quên mật khẩu bước 3: đặt mật khẩu mới; đăng xuất mọi phiên cũ")
    @PostMapping("/reset-password")
    public MessageResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.reset(request);
        return new MessageResponse("Đặt lại mật khẩu thành công. Vui lòng đăng nhập bằng mật khẩu mới.");
    }
}
