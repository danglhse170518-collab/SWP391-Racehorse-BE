package com.rtms.dto.response;

import com.rtms.entity.SupplyTransaction;
import com.rtms.entity.enums.SupplyTxType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SupplyTransactionResponse(Long id, String supplyName, String unit, String areaName, SupplyTxType txType,
                                        BigDecimal quantity, BigDecimal unitPrice, String horseName,
                                        String createdByName, LocalDateTime createdAt, String note) {

    public static SupplyTransactionResponse from(SupplyTransaction t) {
        return new SupplyTransactionResponse(t.getId(), t.getSupply().getName(), t.getSupply().getUnit(),
                t.getArea().getName(), t.getTxType(), t.getQuantity(), t.getUnitPrice(),
                t.getHorse() == null ? null : t.getHorse().getName(),
                t.getCreatedBy() == null ? "Hệ thống" : t.getCreatedBy().getFullName(), t.getCreatedAt(), t.getNote());
    }
}
