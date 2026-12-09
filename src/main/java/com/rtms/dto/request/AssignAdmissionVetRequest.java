package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AssignAdmissionVetRequest(@NotNull @Positive Long vetId) {}
