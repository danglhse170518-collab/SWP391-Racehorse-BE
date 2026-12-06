package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Bác sĩ thú y nhập chỉ số sau buổi tập (BR-16). Khoảng giá trị (nhịp tim 20-250, nhịp thở 4-150, thân nhiệt 35,0-42,0)
 * được kiểm tra trong service để thông báo bằng tiếng Việt rõ từng chỉ số.
 */
public record RecordVitalSignsRequest(
        @NotNull(message = "Vui lòng nhập nhịp tim.") Integer heartRateBpm,
        Integer respiratoryRate,
        @NotNull(message = "Vui lòng nhập thân nhiệt.") BigDecimal temperatureC,
        BigDecimal speedKmh,
        BigDecimal weightKg
) {}
