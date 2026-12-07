package com.rtms.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Bước 3 quên mật khẩu: đặt mật khẩu mới bằng mã đã nhận. */
public record ResetPasswordRequest(
        @NotBlank(message = "Vui lòng nhập email.") @Email(message = "Email không đúng định dạng.") String email,
        @NotBlank(message = "Vui lòng nhập mã.") @Pattern(regexp = "^[0-9]{6}$", message = "Mã gồm 6 chữ số.") String code,
        @NotBlank(message = "Vui lòng nhập mật khẩu mới.")
        @Size(min = 8, max = 72, message = "Mật khẩu mới phải có từ 8 đến 72 ký tự.") String newPassword,
        @NotBlank(message = "Vui lòng nhập lại mật khẩu mới.") String confirmPassword
) {}
