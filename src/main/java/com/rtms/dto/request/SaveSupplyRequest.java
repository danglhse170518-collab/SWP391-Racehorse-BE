package com.rtms.dto.request;

import com.rtms.entity.enums.SupplyCategory;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** Thêm/sửa một vật tư trong danh mục (Club Manager). */
public record SaveSupplyRequest(
        @NotBlank(message = "Vui lòng nhập mã vật tư.")
        @Size(max = 20, message = "Mã vật tư tối đa 20 ký tự.")
        String code,
        @NotBlank(message = "Vui lòng nhập tên vật tư.")
        @Size(max = 150, message = "Tên vật tư tối đa 150 ký tự.")
        String name,
        @NotNull(message = "Vui lòng chọn loại vật tư.")
        SupplyCategory category,
        @NotBlank(message = "Vui lòng nhập đơn vị tính.")
        @Size(max = 20, message = "Đơn vị tính tối đa 20 ký tự.")
        String unit,
        @NotNull(message = "Vui lòng nhập đơn giá.")
        @PositiveOrZero(message = "Đơn giá không được âm.")
        BigDecimal unitPrice,
        @PositiveOrZero(message = "Mức tồn tối thiểu không được âm.")
        BigDecimal minLevel,
        Boolean active
) {}
