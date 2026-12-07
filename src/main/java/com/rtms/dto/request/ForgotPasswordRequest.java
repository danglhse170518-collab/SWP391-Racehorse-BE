package com.rtms.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Bước 1 quên mật khẩu: email nhận mã. */
public record ForgotPasswordRequest(
        @NotBlank(message = "Vui lòng nhập email.") @Email(message = "Email không đúng định dạng.") String email
) {}
