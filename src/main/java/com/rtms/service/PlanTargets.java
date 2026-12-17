package com.rtms.service;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.TrainingPlanTemplate;

/**
 * Bộ thông số mục tiêu của một giáo án (tên, số buổi/tuần, khoảng cự ly, tỷ lệ cường độ), đọc từ snapshot lưu
 * trên giáo án. Chỉ khi giáo án cũ chưa được backfill (cột snapshot còn null) mới lấy tạm từ mẫu nguồn.
 */
public record PlanTargets(String name, Integer sessionsPerWeek, Integer minDistanceM, Integer maxDistanceM,
                   Integer lightPct, Integer mediumPct, Integer heavyPct, Integer minAgeYears) {

    public static PlanTargets of(TrainingPlan p) {
        TrainingPlanTemplate t = p.getTemplate();
        return new PlanTargets(
                p.getName() != null || t == null ? p.getName() : t.getName(),
                p.getSessionsPerWeek() != null || t == null ? p.getSessionsPerWeek() : t.getSessionsPerWeek(),
                p.getMinDistanceM() != null || t == null ? p.getMinDistanceM() : t.getMinDistanceM(),
                p.getMaxDistanceM() != null || t == null ? p.getMaxDistanceM() : t.getMaxDistanceM(),
                p.getLightPct() != null || t == null ? p.getLightPct() : t.getLightPct(),
                p.getMediumPct() != null || t == null ? p.getMediumPct() : t.getMediumPct(),
                p.getHeavyPct() != null || t == null ? p.getHeavyPct() : t.getHeavyPct(),
                p.getMinAgeYears() != null || t == null ? p.getMinAgeYears() : t.getMinAgeYears());
    }
}
