package com.rtms.dto.response;

import com.rtms.entity.CareTaskItem;

import java.math.BigDecimal;

public record CareTaskItemResponse(Integer supplyId, String supplyName, String unit, BigDecimal plannedQuantity,
                                   BigDecimal actualQuantity) {

    public static CareTaskItemResponse from(CareTaskItem i) {
        return new CareTaskItemResponse(i.getSupply().getId(), i.getSupply().getName(), i.getSupply().getUnit(),
                i.getPlannedQuantity(), i.getActualQuantity());
    }
}
