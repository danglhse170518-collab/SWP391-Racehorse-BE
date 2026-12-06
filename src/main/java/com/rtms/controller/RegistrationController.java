package com.rtms.controller;

import com.rtms.dto.request.RegisterOwnerRequest;
import com.rtms.dto.response.LoginResponse;
import com.rtms.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Đăng ký chủ ngựa – không cần đăng nhập, không cần xác minh email. */
@Tag(name = "Đăng ký chủ ngựa")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class RegistrationController {

    private final AuthService authService;

    @Operation(summary = "Đăng ký chủ ngựa và đăng nhập ngay")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse register(@Valid @RequestBody RegisterOwnerRequest request) {
        return authService.register(request);
    }
}
