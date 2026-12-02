package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/**
 * Ngựa bố hoặc mẹ (BR-07): chọn ngựa đã có trong hệ thống bằng horseId,
 * hoặc nhập tên + số đăng ký của ngựa ngoài. Bỏ trống cả hai nghĩa là không rõ.
 */
public record ParentRequest(
        Long horseId,

        @Size(max = 100, message = "Tên ngựa bố/mẹ tối đa 100 ký tự.")
        String name,

        @Size(max = 30, message = "Số đăng ký ngựa bố/mẹ tối đa 30 ký tự.")
        String registrationNo
) {}
