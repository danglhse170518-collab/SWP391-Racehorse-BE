package com.rtms.dto.request;

import com.rtms.entity.enums.RoleCode;
import jakarta.validation.constraints.*;

import java.time.LocalDate;

/** Club Manager tạo tài khoản nhân viên (UC-43). Số chứng chỉ hành nghề bắt buộc với bác sĩ thú y. */
public record CreateStaffAccountRequest(
        @NotNull(message = "Vui lòng chọn vai trò.") RoleCode role,
        @NotBlank(message = "Vui lòng nhập họ tên.") @Size(max = 150, message = "Họ tên tối đa 150 ký tự.") String fullName,
        @NotBlank(message = "Vui lòng nhập email.") @Email(message = "Email không hợp lệ.")
        @Size(max = 150, message = "Email tối đa 150 ký tự.") String email,
        @NotBlank(message = "Vui lòng nhập số điện thoại.")
        @Pattern(regexp = "^0(3|5|7|8|9)\\d{8}$", message = "Số điện thoại gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09.")
        String phone,
        @Size(max = 30, message = "Số chứng chỉ hành nghề tối đa 30 ký tự.") String licenseNumber,
        @Size(max = 100, message = "Chuyên môn tối đa 100 ký tự.") String specialty,
        @Min(value = 0, message = "Số năm kinh nghiệm không được âm.")
        @Max(value = 60, message = "Số năm kinh nghiệm tối đa 60.") Integer experienceYears,
        @PastOrPresent(message = "Ngày vào làm không được ở tương lai.") LocalDate hiredDate
) {}
