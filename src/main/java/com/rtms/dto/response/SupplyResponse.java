package com.rtms.dto.response;

import com.rtms.entity.Supply;
import com.rtms.entity.enums.SupplyCategory;

import java.math.BigDecimal;

public record SupplyResponse(Integer id, String code, String name, SupplyCategory category, String categoryName,
                             String unit, BigDecimal unitPrice, BigDecimal minLevel, boolean active) {

    public static SupplyResponse from(Supply s) {
        return new SupplyResponse(s.getId(), s.getCode(), s.getName(), s.getCategory(),
                s.getCategory().getDisplayName(), s.getUnit(), s.getUnitPrice(), s.getMinLevel(), s.isActive());
    }
}
