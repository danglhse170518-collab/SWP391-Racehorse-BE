package com.rtms.dto.request;

import jakarta.validation.constraints.Size;

/** Huỷ hồ sơ: chủ ngựa có thể bỏ trống lý do; Club Manager (ngựa không đến đúng hẹn) bắt buộc nhập. */
public record CancelAdmissionRequest(@Size(max = 500, message = "Lý do tối đa 500 ký tự.") String reason) {}
