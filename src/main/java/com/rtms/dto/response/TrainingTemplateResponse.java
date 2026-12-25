package com.rtms.dto.response;

import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.enums.ServicePackage;
import com.rtms.entity.enums.TrainingPhase;

/**
 * Giáo án mẫu. phase/phaseName chỉ có ở mẫu cũ (mẫu mới là null). servicePackage null = mẫu cũ chưa chọn gói.
 * recovery: mẫu hồi phục (BR-61).
 */
public record TrainingTemplateResponse(Integer id, TrainingPhase phase, String phaseName, ServicePackage servicePackage,
                                       String servicePackageName, boolean recovery, String name, Integer minAgeYears,
                                       Integer sessionsPerWeek, Integer minDistanceM, Integer maxDistanceM,
                                       Integer lightPct, Integer mediumPct, Integer heavyPct,
                                       Long version, String createdByName, boolean editable, Long createdById, boolean systemDefault) {

    public static TrainingTemplateResponse from(TrainingPlanTemplate t, boolean editable) {
        return new TrainingTemplateResponse(t.getId(), t.getPhase(), t.getPhase() == null ? null : t.getPhase().label(),
                t.getServicePackage(), t.getServicePackage() == null ? null : t.getServicePackage().label(),
                t.isRecovery(), t.getName(), t.getMinAgeYears(),
                t.getSessionsPerWeek(), t.getMinDistanceM(), t.getMaxDistanceM(), t.getLightPct(), t.getMediumPct(),
                t.getHeavyPct(), t.getVersion(), t.getCreatedBy() == null ? null : t.getCreatedBy().getFullName(), editable,
                t.getCreatedBy() == null ? null : t.getCreatedBy().getId(), t.isSystemDefault());
    }

    public static TrainingTemplateResponse from(TrainingPlanTemplate t) {
        return from(t, false);
    }
}
