package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

public record ReassignCareTaskRequest(@NotNull(message = "Vui lòng chọn người chăm ngựa.") Long groomId) {}
