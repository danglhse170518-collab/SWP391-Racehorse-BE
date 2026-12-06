package com.rtms.dto.request;

import com.rtms.entity.enums.HealthStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Kết quả khám nhập chuồng của bác sĩ thú y. */
public record AdmissionExamRequest(
        @Size(max = 1000, message = "Triệu chứng tối đa 1000 ký tự.")
        String symptoms,

        @NotBlank(message = "Vui lòng nhập kết luận khám.")
        @Size(max = 1000, message = "Kết luận tối đa 1000 ký tự.")
        String diagnosis,

        @NotNull(message = "Vui lòng chọn tình trạng sức khoẻ.")
        HealthStatus healthStatus,

        @NotNull(message = "Vui lòng cho biết ngựa có đủ sức khoẻ để tập luyện không.")
        Boolean fitForTraining,

        @DecimalMin(value = "50.0", message = "Cân nặng không hợp lệ.")
        @DecimalMax(value = "1500.0", message = "Cân nặng không hợp lệ.")
        BigDecimal weightKg,

        @PositiveOrZero(message = "Phí khám không được âm.")
        BigDecimal examFee,

        Boolean approvedForAdmission
) {}
