package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ScheduleArrivalRequest(
        @NotNull(message = "Vui lòng chọn ngày ngựa đến.")
        LocalDate arrivalDate
) {}
