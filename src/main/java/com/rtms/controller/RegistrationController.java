package com.rtms.controller;

import com.rtms.dto.request.RegisterRequest;
import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.dto.request.ResendCodeRequest;
import com.rtms.dto.request.VerifyEmailRequest;
import com.rtms.dto.response.MessageResponse;
import com.rtms.dto.response.LoginResponse;
import com.rtms.service.RegistrationService;
import com.rtms.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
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
    private final AuthService authService;

    /** Only local/test mode skips email verification and issues a session immediately. */
    @Value("${app.registration.enabled:false}")
    private boolean immediateRegistrationEnabled;

    @Operation(summary = "Đăng ký chủ ngựa: xác minh email mặc định, đăng nhập ngay khi bật chế độ test")
    @ApiResponse(responseCode = "201", description = "Phiên đăng nhập trong chế độ test; thông báo chờ xác minh trong chế độ mặc định",
            content = @Content(schema = @Schema(oneOf = {LoginResponse.class, MessageResponse.class})))
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Object register(@Valid @RequestBody RegisterOwnerRequest request) {
        if (immediateRegistrationEnabled) return authService.register(request);
        registrationService.register(new RegisterRequest(request.fullName(), request.email(), request.phone(),
                request.password(), request.confirmPassword()));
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
