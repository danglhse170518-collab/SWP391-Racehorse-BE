package com.rtms.dto.response;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.ShiftType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RoutineExamScheduleResponse(LocalDate today, List<Entry> items) {
    public enum Status { UPCOMING, DUE, OVERDUE, COMPLETED }

    public record Entry(Integer areaId, String areaName, Integer stallId, String stallCode,
                        Long horseId, String horseCode, String horseName, HealthStatus healthStatus,
                        BigDecimal weightKg, LocalDate scheduledFor, Status status, Long examId,
                        ShiftType shiftType, List<RoutineExamPlanningResponse.Vet> onDuty) {}
}
