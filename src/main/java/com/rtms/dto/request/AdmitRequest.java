package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

public record AdmitRequest(
        @NotNull(message = "Vui lòng chọn ô chuồng.")
        Integer stallId
) {}
