package com.rtms.dto.response;

import com.rtms.entity.CareTask;
import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.entity.enums.CareTaskType;
import com.rtms.entity.enums.Meal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** overdue: chưa làm và đã quá giờ đến hạn. */
public record CareTaskResponse(Long id, Long horseId, String horseCode, String horseName, String stallCode,
                               CareTaskType taskType, String taskTypeName, Meal meal, String mealName,
                               LocalDate taskDate, LocalTime dueTime, CareTaskStatus status, String statusName,
                               boolean overdue, Long groomId, String groomName, LocalDateTime doneAt,
                               String varianceReason, String groomNote, List<CareTaskItemResponse> items) {

    public static CareTaskResponse from(CareTask t, LocalDateTime now) {
        boolean overdue = t.getStatus() == CareTaskStatus.PENDING && (t.getTaskDate().isBefore(now.toLocalDate())
                || (t.getTaskDate().isEqual(now.toLocalDate()) && t.getDueTime() != null
                    && t.getDueTime().isBefore(now.toLocalTime())));
        var stall = t.getHorse().getStall();
        return new CareTaskResponse(t.getId(), t.getHorse().getId(), t.getHorse().getCode(), t.getHorse().getName(),
                stall == null ? null : stall.getCode(), t.getTaskType(), t.getTaskType().getDisplayName(), t.getMeal(),
                t.getMeal() == null ? null : t.getMeal().getDisplayName(), t.getTaskDate(), t.getDueTime(),
                t.getStatus(), t.getStatus().getDisplayName(), overdue,
                t.getGroom() == null ? null : t.getGroom().getId(),
                t.getGroom() == null ? null : t.getGroom().getFullName(), t.getDoneAt(), t.getVarianceReason(),
                t.getGroomNote(), t.getItems().stream().map(CareTaskItemResponse::from).toList());
    }
}
