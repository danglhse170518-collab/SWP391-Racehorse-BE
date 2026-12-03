package com.rtms.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Groom xác nhận việc. items bỏ trống nghĩa là cho đúng lượng theo khẩu phần.
 * Lệch quá 10% phải có varianceReason (BR-45); abnormal = true thì báo Vet.
 */
public record ConfirmCareTaskRequest(
        List<@Valid ConfirmCareItemRequest> items,
        @Size(max = 200, message = "Lý do tối đa 200 ký tự.") String varianceReason,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note,
        boolean abnormal
) {}
