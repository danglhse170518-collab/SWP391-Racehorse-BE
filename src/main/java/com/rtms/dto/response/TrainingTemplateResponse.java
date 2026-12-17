package com.rtms.dto.response;

import com.rtms.entity.TrainingPlanTemplate;
import com.rtms.entity.enums.TrainingPhase;

public record TrainingTemplateResponse(Integer id, TrainingPhase phase, String phaseName, String name, Integer minAgeYears,
                                       Integer sessionsPerWeek, Integer minDistanceM, Integer maxDistanceM,
                                       Integer lightPct, Integer mediumPct, Integer heavyPct,
                                       Long version, String createdByName, boolean editable) {

    public static TrainingTemplateResponse from(TrainingPlanTemplate t, boolean editable) {
        return new TrainingTemplateResponse(t.getId(), t.getPhase(), t.getPhase().label(), t.getName(), t.getMinAgeYears(),
                t.getSessionsPerWeek(), t.getMinDistanceM(), t.getMaxDistanceM(), t.getLightPct(), t.getMediumPct(),
                t.getHeavyPct(), t.getVersion(), t.getCreatedBy() == null ? null : t.getCreatedBy().getFullName(), editable);
    }

    public static TrainingTemplateResponse from(TrainingPlanTemplate t) {
        return from(t, false);
    }
}
