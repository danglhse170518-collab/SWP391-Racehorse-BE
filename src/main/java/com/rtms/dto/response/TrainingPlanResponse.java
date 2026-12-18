package com.rtms.dto.response;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.service.PlanTargets;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Giáo án huấn luyện. notes: lưu ý khi tạo (ví dụ ngựa đang Theo dõi chỉ được tập Nhẹ); sessions chỉ có ở chi tiết. name...heavyPct: bộ thông số riêng của giáo án (không đổi khi mẫu bị sửa). horseServicePackage: gói đã ghi của ngựa, null = chưa rõ gói. */
public record TrainingPlanResponse(Long id, Long horseId, String horseCode, String horseName, Long trainerId,
                                   String trainerName, Integer templateId, String templateName, TrainingPhase phase,
                                   String phaseName, LocalDate startDate, LocalDate endDate, String goal,
                                   PlanStatus status, String statusName, LocalDateTime closedAt, LocalDateTime createdAt,
                                   List<String> notes, List<TrainingSessionResponse> sessions,
                                   String name, Integer minAgeYears, Integer sessionsPerWeek, Integer minDistanceM,
                                   Integer maxDistanceM, Integer lightPct, Integer mediumPct, Integer heavyPct,
                                   boolean customized, Long version,
                                   String horseServicePackage, String horseServicePackageLabel) {

    public static TrainingPlanResponse from(TrainingPlan p, List<String> notes, List<TrainingSessionResponse> sessions) {
        PlanTargets t = PlanTargets.of(p);
        return new TrainingPlanResponse(p.getId(), p.getHorse().getId(), p.getHorse().getCode(), p.getHorse().getName(),
                p.getTrainer().getId(), p.getTrainer().getFullName(),
                p.getTemplate() == null ? null : p.getTemplate().getId(),
                p.getTemplate() == null ? null : p.getTemplate().getName(), p.getPhase(), p.getPhase() == null ? null : p.getPhase().label(),
                p.getStartDate(), p.getEndDate(), p.getGoal(), p.getStatus(), p.getStatus().label(), p.getClosedAt(),
                p.getCreatedAt(), notes, sessions,
                t.name(), t.minAgeYears(), t.sessionsPerWeek(), t.minDistanceM(), t.maxDistanceM(), t.lightPct(),
                t.mediumPct(), t.heavyPct(), p.isCustomized(), p.getVersion(),
                p.getHorse().getServicePackage() == null ? null : p.getHorse().getServicePackage().name(),
                p.getHorse().getServicePackage() == null ? null : p.getHorse().getServicePackage().label());
    }

    /** Danh sách: không kèm buổi tập và lưu ý. */
    public static TrainingPlanResponse summary(TrainingPlan p) {
        return from(p, List.of(), List.of());
    }
}
