package com.rtms.dto.request;

import com.rtms.entity.enums.RoleCode;
import com.rtms.validation.PhoneNumber;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Sửa thông tin và đổi vai trò của tài khoản nhân viên. */
public record UpdateStaffRequest(
        @NotBlank(message = "Vui lòng nhập họ tên.")
        @Size(max = 150, message = "Họ tên tối đa 150 ký tự.")
        String fullName,

        @PhoneNumber
        String phone,

        @NotNull(message = "Vui lòng chọn vai trò.")
        RoleCode role
) {}
