package com.rtms.dto.response;

import com.rtms.entity.DietItem;
import com.rtms.entity.enums.Meal;

import java.math.BigDecimal;

public record DietItemResponse(Long id, Meal meal, String mealName, Integer supplyId, String supplyName, String unit,
                               BigDecimal quantity) {

    public static DietItemResponse from(DietItem i) {
        return new DietItemResponse(i.getId(), i.getMeal(), i.getMeal().getDisplayName(), i.getSupply().getId(),
                i.getSupply().getName(), i.getSupply().getUnit(), i.getQuantity());
    }
}
