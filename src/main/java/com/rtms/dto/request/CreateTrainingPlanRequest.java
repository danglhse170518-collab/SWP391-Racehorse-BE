package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Head Trainer lập giáo án từ giáo án mẫu của một giai đoạn (BR-12). */
public record CreateTrainingPlanRequest(
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
        @NotNull(message = "Vui lòng chọn giáo án mẫu.") Integer templateId,
        @NotNull(message = "Vui lòng chọn ngày bắt đầu.") LocalDate startDate,
        @NotNull(message = "Vui lòng chọn ngày kết thúc.") LocalDate endDate,
        @Size(max = 500, message = "Mục tiêu tối đa 500 ký tự.") String goal
) {}
