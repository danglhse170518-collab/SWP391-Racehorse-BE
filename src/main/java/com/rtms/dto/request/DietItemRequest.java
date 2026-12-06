package com.rtms.dto.request;

import com.rtms.entity.enums.Meal;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record DietItemRequest(
        @NotNull(message = "Vui lòng chọn bữa.") Meal meal,
        @NotNull(message = "Vui lòng chọn thức ăn.") Integer supplyId,
        @NotNull(message = "Vui lòng nhập lượng.") @Positive(message = "Lượng phải lớn hơn 0.") BigDecimal quantity
) {}
