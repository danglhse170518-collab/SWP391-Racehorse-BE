package com.rtms.dto.response;

import com.rtms.entity.SupplyRequest;
import com.rtms.entity.enums.SupplyRequestStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SupplyRequestResponse(Long id, Integer supplyId, String supplyName, String unit, Integer areaId,
                                    String areaName, BigDecimal quantity, SupplyRequestStatus status,
                                    String statusName, String requestedByName, LocalDateTime requestedAt,
                                    String decidedByName, LocalDateTime decidedAt, String decisionNote,
                                    String receivedByName, LocalDateTime receivedAt) {

    public static SupplyRequestResponse from(SupplyRequest r) {
        return new SupplyRequestResponse(r.getId(), r.getSupply().getId(), r.getSupply().getName(),
                r.getSupply().getUnit(), r.getArea().getId(), r.getArea().getName(), r.getQuantity(), r.getStatus(),
                r.getStatus().getDisplayName(), r.getRequestedBy().getFullName(), r.getRequestedAt(),
                r.getDecidedBy() == null ? null : r.getDecidedBy().getFullName(), r.getDecidedAt(),
                r.getDecisionNote(), r.getReceivedBy() == null ? null : r.getReceivedBy().getFullName(),
                r.getReceivedAt());
    }
}
