package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record StockCountItemRequest(
        @NotNull(message = "Vui lòng chọn vật tư.") Integer supplyId,
        @NotNull(message = "Vui lòng nhập số đếm được.") @PositiveOrZero(message = "Số đếm được không được âm.")
        BigDecimal countedQuantity,
        @Size(max = 200, message = "Lý do tối đa 200 ký tự.") String reason
) {}
