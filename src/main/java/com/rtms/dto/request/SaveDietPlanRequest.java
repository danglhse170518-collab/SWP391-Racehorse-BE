package com.rtms.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Head Trainer đề xuất hoặc sửa khẩu phần (BR-25). */
public record SaveDietPlanRequest(
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
        @NotEmpty(message = "Khẩu phần phải có ít nhất một món.") List<@Valid DietItemRequest> items
) {}
