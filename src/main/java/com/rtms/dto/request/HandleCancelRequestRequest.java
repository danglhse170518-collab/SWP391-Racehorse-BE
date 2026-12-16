package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/** Ghi chú của Head Trainer khi duyệt (tuỳ chọn) hoặc từ chối (bắt buộc, kiểm tra trong service). */
public record HandleCancelRequestRequest(
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note
) {}
