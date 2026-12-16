package com.rtms.dto.response;

import com.rtms.entity.enums.HealthStatus;

import java.time.LocalDate;
import java.util.List;

public record PreventiveCareBoard(LocalDate today, List<Area> areas) {
    public record Area(Integer areaId, String areaName, int horseCount, List<HorseRow> horses) {}

    public record HorseRow(Long horseId, String horseCode, String horseName, Integer stallId, String stallCode,
                           HealthStatus healthStatus, LocalDate admittedAt, Long daysSinceAdmission,
                           int scheduledCount, int overdueCount, LocalDate nextDueDate, Long daysRemaining) {}
}
