package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

/** Groom/Vet lập phiếu yêu cầu vật tư (BR-28). Vet bỏ trống areaId thì là kho thuốc. */
public record SubmitSupplyRequest(
        @NotNull(message = "Vui lòng chọn vật tư.") Integer supplyId,
        Integer areaId,
        @NotNull(message = "Vui lòng nhập số lượng.") @Positive(message = "Số lượng phải lớn hơn 0.") BigDecimal quantity
) {}
