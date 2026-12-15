package com.rtms.dto.request;

import com.rtms.entity.enums.CoverageMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Manager bố trí trực thay một ngựa từ hôm nay (không qua yêu cầu nghỉ). */
public record CreateGroomCoverageRequest(
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
        @NotNull(message = "Vui lòng chọn Groom trực thay.") Long substituteId,
        @NotNull(message = "Vui lòng chọn thời hạn trực thay.") CoverageMode mode,
        LocalDate endDate,
        @NotBlank(message = "Vui lòng nhập lý do.") @Size(max = 500, message = "Lý do tối đa 500 ký tự.") String reason
) {}
