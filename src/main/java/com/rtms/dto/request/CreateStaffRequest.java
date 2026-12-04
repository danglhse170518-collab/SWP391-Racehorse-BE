package com.rtms.dto.request;

import com.rtms.entity.enums.RoleCode;
import com.rtms.validation.PhoneNumber;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Quản lý tạo tài khoản nhân viên. Bỏ trống temporaryPassword để hệ thống tự sinh mật khẩu tạm. */
public record CreateStaffRequest(
        @NotBlank(message = "Vui lòng nhập họ tên.")
        @Size(max = 150, message = "Họ tên tối đa 150 ký tự.")
        String fullName,

        @NotBlank(message = "Vui lòng nhập email.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 255, message = "Email quá dài.")
        String email,

        @PhoneNumber
        String phone,

        @NotNull(message = "Vui lòng chọn vai trò.")
        RoleCode role,

        @Size(min = 8, max = 72, message = "Mật khẩu tạm phải có từ 8 đến 72 ký tự.")
        String temporaryPassword
) {}
