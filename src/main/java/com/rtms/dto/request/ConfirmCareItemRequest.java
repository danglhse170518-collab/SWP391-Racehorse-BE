package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public record ConfirmCareItemRequest(
        @NotNull(message = "Thiếu món cần xác nhận.") Integer supplyId,
        @NotNull(message = "Vui lòng nhập lượng thực tế.") @PositiveOrZero(message = "Lượng thực tế không được âm.")
        BigDecimal actualQuantity
) {}
