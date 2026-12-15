package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Groom báo nghỉ; để trống ngày kết thúc khi chưa biết ngày quay lại. */
public record CreateGroomLeaveRequest(
        @NotNull(message = "Vui lòng chọn ngày bắt đầu nghỉ.") LocalDate startDate,
        LocalDate endDate,
        @NotBlank(message = "Vui lòng nhập lý do nghỉ.") @Size(max = 500, message = "Lý do tối đa 500 ký tự.") String reason
) {}
