package com.rtms.dto.response;

import com.rtms.entity.DietPlan;
import com.rtms.entity.enums.DietPlanStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record DietPlanResponse(Long id, Long horseId, String horseCode, String horseName, DietPlanStatus status,
                               String statusName, Long proposedById, String proposedByName, String approvedByName, String vetNote,
                               LocalDate validFrom, LocalDateTime createdAt, List<DietItemResponse> items) {

    public static DietPlanResponse from(DietPlan p) {
        return new DietPlanResponse(p.getId(), p.getHorse().getId(), p.getHorse().getCode(), p.getHorse().getName(),
                p.getStatus(), p.getStatus().getDisplayName(), p.getProposedBy().getId(), p.getProposedBy().getFullName(),
                p.getApprovedBy() == null ? null : p.getApprovedBy().getFullName(), p.getVetNote(), p.getValidFrom(),
                p.getCreatedAt(), p.getItems().stream().map(DietItemResponse::from).toList());
    }

    /** Danh sách: không kèm món. */
    public static DietPlanResponse summary(DietPlan p) {
        return new DietPlanResponse(p.getId(), p.getHorse().getId(), p.getHorse().getCode(), p.getHorse().getName(),
                p.getStatus(), p.getStatus().getDisplayName(), p.getProposedBy().getId(), p.getProposedBy().getFullName(), null, p.getVetNote(),
                p.getValidFrom(), p.getCreatedAt(), List.of());
    }
}
