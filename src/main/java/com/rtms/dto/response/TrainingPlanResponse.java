package com.rtms.dto.response;

import com.rtms.entity.TrainingPlan;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Giáo án huấn luyện. notes: lưu ý khi tạo (ví dụ ngựa đang Theo dõi chỉ được tập Nhẹ); sessions chỉ có ở chi tiết. */
public record TrainingPlanResponse(Long id, Long horseId, String horseCode, String horseName, Long trainerId,
                                   String trainerName, Integer templateId, String templateName, TrainingPhase phase,
                                   String phaseName, LocalDate startDate, LocalDate endDate, String goal,
                                   PlanStatus status, String statusName, LocalDateTime closedAt, LocalDateTime createdAt,
                                   List<String> notes, List<TrainingSessionResponse> sessions) {

    public static TrainingPlanResponse from(TrainingPlan p, List<String> notes, List<TrainingSessionResponse> sessions) {
        return new TrainingPlanResponse(p.getId(), p.getHorse().getId(), p.getHorse().getCode(), p.getHorse().getName(),
                p.getTrainer().getId(), p.getTrainer().getFullName(),
                p.getTemplate() == null ? null : p.getTemplate().getId(),
                p.getTemplate() == null ? null : p.getTemplate().getName(), p.getPhase(), p.getPhase().label(),
                p.getStartDate(), p.getEndDate(), p.getGoal(), p.getStatus(), p.getStatus().label(), p.getClosedAt(),
                p.getCreatedAt(), notes, sessions);
    }

    /** Danh sách: không kèm buổi tập và lưu ý. */
    public static TrainingPlanResponse summary(TrainingPlan p) {
        return from(p, List.of(), List.of());
    }
}
