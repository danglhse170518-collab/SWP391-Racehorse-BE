package com.rtms.dto.request;

import com.rtms.entity.enums.CoverageMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Manager duyệt nghỉ: chọn thời hạn trực thay (trong ngày, đến một ngày, đến khi Groom chính quay lại) và một
 * Groom trực thay cho mỗi ngựa của Groom nghỉ.
 */
public record ApproveGroomLeaveRequest(
        @NotNull(message = "Vui lòng chọn thời hạn trực thay.") CoverageMode mode,
        LocalDate endDate,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note,
        List<@Valid CoverAssignment> assignments
) {
    public record CoverAssignment(
            @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
            @NotNull(message = "Vui lòng chọn Groom trực thay.") Long substituteId
    ) {}
}
