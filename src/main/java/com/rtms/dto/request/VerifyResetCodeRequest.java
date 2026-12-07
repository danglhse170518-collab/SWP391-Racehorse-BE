package com.rtms.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Bước 2 quên mật khẩu: kiểm tra mã trước khi cho nhập mật khẩu mới. */
public record VerifyResetCodeRequest(
        @NotBlank(message = "Vui lòng nhập email.") @Email(message = "Email không đúng định dạng.") String email,
        @NotBlank(message = "Vui lòng nhập mã.") @Pattern(regexp = "^[0-9]{6}$", message = "Mã gồm 6 chữ số.") String code
) {}
