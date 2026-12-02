package com.rtms.controller;

import com.rtms.dto.request.RegisterRequest;
import com.rtms.dto.request.ResendCodeRequest;
import com.rtms.dto.request.VerifyEmailRequest;
import com.rtms.dto.response.MessageResponse;
import com.rtms.service.RegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Đăng ký chủ ngựa và xác minh email – không cần đăng nhập. */
@Tag(name = "Đăng ký chủ ngựa")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;

    @Operation(summary = "Đăng ký tài khoản chủ ngựa, gửi mã 6 số qua email")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageResponse register(@Valid @RequestBody RegisterRequest request) {
        registrationService.register(request);
        return new MessageResponse("Đăng ký thành công. Vui lòng nhập mã xác minh đã gửi tới email của bạn.");
    }

    @Operation(summary = "Xác minh email bằng mã 6 số")
    @PostMapping("/verify-email")
    public MessageResponse verify(@Valid @RequestBody VerifyEmailRequest request) {
        registrationService.verify(request.email(), request.code());
        return new MessageResponse("Xác minh email thành công. Bạn có thể đăng nhập.");
    }

    @Operation(summary = "Gửi lại mã xác minh (sau 60 giây, tối đa 5 lần/ngày)")
    @PostMapping("/resend-code")
    public MessageResponse resend(@Valid @RequestBody ResendCodeRequest request) {
        registrationService.resend(request.email());
        return new MessageResponse("Đã gửi mã xác minh mới tới email của bạn.");
    }
}
