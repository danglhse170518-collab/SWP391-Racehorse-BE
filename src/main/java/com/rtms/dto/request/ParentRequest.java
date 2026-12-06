package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/**
 * Ngựa bố hoặc mẹ (BR-07). Gửi một trong hai cách:
 * - horseId: chọn ngựa đã có trong hệ thống;
 * - name (+ registrationNo): ngựa ngoài câu lạc bộ, hệ thống lưu thành ngựa External.
 * Bỏ trống cả hai nếu không rõ.
 */
public record ParentRequest(
        Long horseId,

        @Size(max = 100, message = "Tên ngựa bố/mẹ tối đa 100 ký tự.")
        String name,

        @Size(max = 30, message = "Số đăng ký tối đa 30 ký tự.")
        String registrationNo
) {}
