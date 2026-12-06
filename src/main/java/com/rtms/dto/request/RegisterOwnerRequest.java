package com.rtms.dto.request;

import com.rtms.validation.PhoneNumber;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Self-registration is restricted to HORSE_OWNER; the caller cannot choose a role. */
public record RegisterOwnerRequest(
        @NotBlank(message = "Vui lòng nhập họ tên.")
        @Size(max = 150, message = "Họ tên không quá 150 ký tự.")
        String fullName,

        @NotBlank(message = "Vui lòng nhập email.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 150, message = "Email không quá 150 ký tự.")
        String email,

        @NotBlank(message = "Vui lòng nhập số điện thoại.")
        @PhoneNumber
        String phone,

        @NotBlank(message = "Vui lòng nhập mật khẩu.")
        @Size(min = 8, max = 72, message = "Mật khẩu phải có từ 8 đến 72 ký tự.")
        String password,

        @NotBlank(message = "Vui lòng nhập lại mật khẩu.")
        String confirmPassword
) {}
