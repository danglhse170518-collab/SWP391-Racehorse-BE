package com.rtms.dto.request;

import com.rtms.entity.enums.HealthStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** Kết quả khám nhập chuồng của bác sĩ thú y (BR-09, BR-54). */
public record AdmissionExamRequest(
        @Size(max = 1000, message = "Triệu chứng tối đa 1000 ký tự.")
        String symptoms,

        @NotBlank(message = "Vui lòng nhập chẩn đoán.")
        @Size(max = 1000, message = "Chẩn đoán tối đa 1000 ký tự.")
        String diagnosis,

        @Size(max = 1000, message = "Hướng điều trị tối đa 1000 ký tự.")
        String treatmentPlan,

        @NotNull(message = "Vui lòng chọn tình trạng sức khoẻ.")
        HealthStatus healthStatus,

        @DecimalMin(value = "50.0", message = "Cân nặng phải từ 50 kg.")
        @DecimalMax(value = "1500.0", message = "Cân nặng tối đa 1500 kg.")
        @Digits(integer = 4, fraction = 1, message = "Cân nặng có tối đa 1 chữ số thập phân.")
        BigDecimal weightKg,

        @PositiveOrZero(message = "Phí khám không được âm.")
        @Digits(integer = 12, fraction = 0, message = "Phí khám là số nguyên.")
        BigDecimal examFee
) {}
