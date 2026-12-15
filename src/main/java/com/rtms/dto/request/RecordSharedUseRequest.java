package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Ghi lượng vật tư dùng chung cho cả khu (chất độn chuồng, thuốc sát trùng, dụng cụ) - BR-42. */
public record RecordSharedUseRequest(
        @NotNull(message = "Vui lòng chọn vật tư.") Integer supplyId,
        @NotNull(message = "Vui lòng chọn khu.") Integer areaId,
        @NotNull(message = "Vui lòng nhập số lượng.") @Positive(message = "Số lượng phải lớn hơn 0.") BigDecimal quantity,
        @Size(max = 200, message = "Ghi chú tối đa 200 ký tự.") String note
) {}
