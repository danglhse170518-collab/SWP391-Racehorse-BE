package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/** Ghi chú tuỳ chọn của chủ ngựa khi duyệt hoặc từ chối lượt đăng ký. */
public record OwnerDecisionRequest(
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note
) {}
