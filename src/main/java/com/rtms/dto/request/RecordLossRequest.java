package com.rtms.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** Club Manager ghi hao hụt (hư hỏng) – tính vào trung tâm, không tính cho chủ ngựa (BR-46). */
public record RecordLossRequest(
        @NotNull(message = "Vui lòng chọn vật tư.") Integer supplyId,
        @NotNull(message = "Vui lòng chọn khu.") Integer areaId,
        @NotNull(message = "Vui lòng nhập số lượng.") @Positive(message = "Số lượng phải lớn hơn 0.") BigDecimal quantity,
        @NotBlank(message = "Vui lòng nhập lý do.") @Size(max = 200, message = "Lý do tối đa 200 ký tự.") String reason
) {}
