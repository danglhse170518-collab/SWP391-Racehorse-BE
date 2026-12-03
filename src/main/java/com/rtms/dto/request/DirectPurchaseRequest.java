package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Club Manager nhập kho do mua trực tiếp (BR-43). */
public record DirectPurchaseRequest(
        @NotNull(message = "Vui lòng chọn vật tư.") Integer supplyId,
        @NotNull(message = "Vui lòng chọn khu nhập.") Integer areaId,
        @NotNull(message = "Vui lòng nhập số lượng.") @Positive(message = "Số lượng phải lớn hơn 0.") BigDecimal quantity,
        @NotNull(message = "Vui lòng nhập giá mua.") @PositiveOrZero(message = "Giá mua không được âm.") BigDecimal unitPrice
) {}
