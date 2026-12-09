package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ClubHolidayRequest(@NotBlank @Size(max = 120) String name) {}
