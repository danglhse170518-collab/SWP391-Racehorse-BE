package com.rtms.dto.request;

import com.rtms.entity.enums.ShiftType;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Map;

public record RoutineExamPlanRequest(
        @NotNull LocalDate startDate,
        @Positive(message = "Chu kỳ khám phải từ 1 tuần.") int intervalWeeks,
        @NotEmpty(message = "Vui lòng chọn ít nhất một ngày khám.")
        Map<@NotNull DayOfWeek, @NotNull ShiftType> shifts
) {}
