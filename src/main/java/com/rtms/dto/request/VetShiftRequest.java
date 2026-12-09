package com.rtms.dto.request;

import com.rtms.entity.enums.ShiftType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

public record VetShiftRequest(@NotNull @Positive Long vetId, @NotNull LocalDate shiftDate,
                              @NotNull ShiftType shiftType) {}
