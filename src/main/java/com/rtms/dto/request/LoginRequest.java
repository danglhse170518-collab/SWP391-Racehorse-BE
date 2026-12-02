package com.rtms.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Vui lòng nhập email.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 255, message = "Email quá dài.")
        String email,

        @NotBlank(message = "Vui lòng nhập mật khẩu.")
        @Size(max = 72, message = "Mật khẩu quá dài.")
        String password
) {}
