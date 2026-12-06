package com.rtms.dto.response;

import com.rtms.entity.StockCount;
import com.rtms.entity.StockCountItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record StockCountResponse(Long id, Integer areaId, String areaName, String countedByName,
                                 LocalDateTime countedAt, String note, List<Line> items) {

    public record Line(Integer supplyId, String supplyName, String unit, BigDecimal bookQuantity,
                       BigDecimal countedQuantity, BigDecimal difference, String reason) {
        static Line from(StockCountItem i) {
            return new Line(i.getSupply().getId(), i.getSupply().getName(), i.getSupply().getUnit(),
                    i.getBookQuantity(), i.getCountedQuantity(), i.getDifference(), i.getReason());
        }
    }

    public static StockCountResponse from(StockCount c) {
        return new StockCountResponse(c.getId(), c.getArea().getId(), c.getArea().getName(),
                c.getCountedBy().getFullName(), c.getCountedAt(), c.getNote(),
                c.getItems().stream().map(Line::from).toList());
    }

    public static StockCountResponse summary(StockCount c) {
        return new StockCountResponse(c.getId(), c.getArea().getId(), c.getArea().getName(),
                c.getCountedBy().getFullName(), c.getCountedAt(), c.getNote(), List.of());
    }
}
