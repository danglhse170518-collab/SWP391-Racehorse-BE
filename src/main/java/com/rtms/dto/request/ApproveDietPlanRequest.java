package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Vet duyệt khẩu phần; bỏ trống ngày thì áp dụng từ hôm nay. */
public record ApproveDietPlanRequest(
        LocalDate validFrom,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note
) {}
