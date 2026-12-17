package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/** Body tùy chọn của POST /complete: ghi chú ngắn của Groom hoặc Head Trainer khi xác nhận hoàn thành. */
public record CompleteSessionRequest(
        @Size(max = 1000, message = "Ghi chú hoàn thành tối đa 1000 ký tự.") String completionNote
) {}
