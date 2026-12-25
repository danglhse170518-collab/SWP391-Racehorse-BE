package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;

public record RestoreTrainingPlanRequest(
        @NotNull(message = "Chọn ngày bắt đầu mới.") LocalDate startDate,
        @NotNull(message = "Chọn ngày kết thúc mới.") LocalDate endDate,
        @NotNull(message = "Vui lòng tải lại giáo án.") @PositiveOrZero Long version
) {}
