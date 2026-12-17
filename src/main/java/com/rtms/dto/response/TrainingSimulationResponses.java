package com.rtms.dto.response;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Các phản hồi của API mô phỏng buổi tập. */
public final class TrainingSimulationResponses {

    private TrainingSimulationResponses() {
    }

    /** Kết quả bắt đầu hoặc lưu lô: lastSavedElapsedMs là mốc cuối đã lưu (null khi chưa có điểm). */
    public record Run(UUID runId, Long sessionId, String status, LocalDateTime startedAt, Long lastSavedElapsedMs) {
    }

    public record Point(Long elapsedMs, JsonNode payload) {
    }

    /** hasData=false khi buổi chưa có mô phỏng (buổi cũ): không lỗi, kèm message rõ ràng. */
    public record Session(Long sessionId, boolean hasData, String message, UUID runId, String status, Long writerUserId,
                          LocalDateTime startedAt, Long lastSavedElapsedMs, List<Point> points) {
    }

    public record HorseItem(Long sessionId, LocalDate sessionDate, UUID runId, String status, LocalDateTime startedAt,
                            Long lastSavedElapsedMs, long pointCount) {
    }
}
