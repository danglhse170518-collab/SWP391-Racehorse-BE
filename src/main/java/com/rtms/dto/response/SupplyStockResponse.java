package com.rtms.dto.response;

import com.rtms.entity.SupplyStock;
import com.rtms.entity.enums.SupplyCategory;

import java.math.BigDecimal;

/** Tồn kho một vật tư trong một khu. low: dưới mức tối thiểu; mismatch: sổ sách âm, cần kiểm kê (BR-27). */
public record SupplyStockResponse(Integer supplyId, String supplyCode, String supplyName, SupplyCategory category,
                                  String unit, Integer areaId, String areaName, BigDecimal quantity,
                                  BigDecimal minLevel, boolean low, boolean mismatch) {

    public static SupplyStockResponse from(SupplyStock s) {
        BigDecimal min = s.getSupply().getMinLevel();
        boolean low = min != null && s.getQuantity().compareTo(min) < 0;
        return new SupplyStockResponse(s.getSupply().getId(), s.getSupply().getCode(), s.getSupply().getName(),
                s.getSupply().getCategory(), s.getSupply().getUnit(), s.getArea().getId(), s.getArea().getName(),
                s.getQuantity(), min, low, s.getQuantity().signum() < 0);
    }
}
