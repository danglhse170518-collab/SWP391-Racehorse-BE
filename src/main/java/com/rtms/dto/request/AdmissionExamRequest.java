package com.rtms.dto.request;

import com.rtms.entity.enums.HealthStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PastOrPresent;
import java.math.BigDecimal;
import java.time.LocalDate;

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
        @Digits(integer = 4, fraction = 1) BigDecimal weightKg,

        @PositiveOrZero(message = "Phí khám không được âm.")
        @Digits(integer = 12, fraction = 0) BigDecimal examFee,

        Boolean approvedForAdmission,
        @Min(20) @Max(250) Integer heartRateBpm,
        @Min(4) @Max(150) Integer respiratoryRate,
        @DecimalMin("35") @DecimalMax("42") @Digits(integer = 2, fraction = 1) BigDecimal temperatureC,
        @PastOrPresent LocalDate lastVaccinationDate,
        @PastOrPresent LocalDate lastDewormingDate,
        @PastOrPresent LocalDate lastFarrierDate
) {
    @AssertTrue(message = "Nhập đủ nhịp tim, nhịp thở và thân nhiệt.")
    public boolean isVitalsComplete() {
        return (heartRateBpm == null && respiratoryRate == null && temperatureC == null)
                || (heartRateBpm != null && respiratoryRate != null && temperatureC != null);
    }
}
