package com.rtms.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;
import java.util.UUID;

/** Một lô điểm mô phỏng gửi lên theo runId do máy chủ cấp; gửi lại cùng lô không tạo trùng. */
public record SaveSimulationBatchRequest(
        @NotNull(message = "Thiếu runId.") UUID runId,
        @NotEmpty(message = "Lô điểm không được trống.") @Size(max = 500, message = "Mỗi lô tối đa 500 điểm.") List<@Valid Point> points) {

    public record Point(@NotNull(message = "Thiếu elapsedMs.") @PositiveOrZero(message = "elapsedMs không được âm.") Long elapsedMs,
                        JsonNode payload) {
    }
}
