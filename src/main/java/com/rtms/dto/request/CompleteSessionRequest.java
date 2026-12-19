package com.rtms.dto.request;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Body tùy chọn của POST /complete: ghi chú ngắn của Groom hoặc Head Trainer khi xác nhận hoàn thành.
 * runId và savedDistanceM đi cùng nhau khi buổi có lượt mô phỏng: cự ly đã lưu nhỏ hơn cự ly buổi thì completionNote là bắt buộc.
 */
public record CompleteSessionRequest(
        @Size(max = 1000, message = "Ghi chú hoàn thành tối đa 1000 ký tự.") String completionNote,
        UUID runId,
        @PositiveOrZero(message = "Cự ly đã lưu không được âm.") Integer savedDistanceM
) {
    public CompleteSessionRequest(String completionNote) {
        this(completionNote, null, null);
    }
}
