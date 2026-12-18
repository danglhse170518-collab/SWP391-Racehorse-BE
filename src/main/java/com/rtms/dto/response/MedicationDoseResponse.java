package com.rtms.dto.response;

import com.rtms.entity.CareTask;
import com.rtms.entity.CareTaskItem;
import com.rtms.entity.enums.CareTaskStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** Một liều cho thuốc theo đơn: giờ uống, trạng thái, Groom phụ trách và lượng đã cho. */
public record MedicationDoseResponse(Long taskId, LocalDate date, LocalTime dueTime, CareTaskStatus status,
                                     String statusName, boolean overdue, String groomName, LocalDateTime doneAt,
                                     BigDecimal plannedQuantity, BigDecimal actualQuantity, String groomNote) {

    public static MedicationDoseResponse from(CareTask t, LocalDateTime now) {
        boolean overdue = t.getStatus() == CareTaskStatus.PENDING && (t.getTaskDate().isBefore(now.toLocalDate())
                || (t.getTaskDate().isEqual(now.toLocalDate()) && t.getDueTime() != null
                    && t.getDueTime().isBefore(now.toLocalTime())));
        CareTaskItem item = t.getItems().isEmpty() ? null : t.getItems().getFirst();
        return new MedicationDoseResponse(t.getId(), t.getTaskDate(), t.getDueTime(), t.getStatus(),
                t.getStatus().getDisplayName(), overdue, t.getGroom() == null ? null : t.getGroom().getFullName(),
                t.getDoneAt(), item == null ? null : item.getPlannedQuantity(), item == null ? null : item.getActualQuantity(),
                t.getGroomNote());
    }
}
