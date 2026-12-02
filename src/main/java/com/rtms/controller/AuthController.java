package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ChangePasswordRequest;
import com.rtms.dto.request.LoginRequest;
import com.rtms.dto.response.LoginResponse;
import com.rtms.dto.response.UserInfo;
import com.rtms.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "Đăng nhập bằng email và mật khẩu, trả về JWT")
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(summary = "Đăng xuất: huỷ token hiện tại", security = @SecurityRequirement(name = "bearerAuth"))
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@AuthenticationPrincipal AuthUser user) {
        authService.logout(user);
        return ResponseEntity.ok(Map.of("message", "Đăng xuất thành công."));
    }

    @Operation(summary = "Thông tin tài khoản đang đăng nhập", security = @SecurityRequirement(name = "bearerAuth"))
    @GetMapping("/me")
    public UserInfo me(@AuthenticationPrincipal AuthUser user) {
        return authService.me(user);
    }

    @Operation(summary = "Đổi mật khẩu (bắt buộc ở lần đăng nhập đầu), trả về token mới",
            security = @SecurityRequirement(name = "bearerAuth"))
    @PostMapping("/change-password")
    public LoginResponse changePassword(@AuthenticationPrincipal AuthUser user,
                                        @Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(user, request);
    }
}
