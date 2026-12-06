package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

/** Head Trainer đăng ký ngựa vào giải (BR-29). */
public record RegisterRaceEntryRequest(
        @NotNull(message = "Vui lòng chọn giải.") Long raceId,
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId
) {}
