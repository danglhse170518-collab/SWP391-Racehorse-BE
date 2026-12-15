package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Dòng điều chỉnh hoá đơn nháp (giảm trừ dùng số âm), bắt buộc có lý do. */
public record AdjustmentRequest(
        @NotNull(message = "Vui lòng nhập số tiền điều chỉnh.") BigDecimal amount,
        @NotBlank(message = "Vui lòng nhập lý do điều chỉnh.") @Size(max = 500, message = "Lý do tối đa 500 ký tự.") String reason
) {}
