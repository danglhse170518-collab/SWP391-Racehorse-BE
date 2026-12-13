package com.rtms.dto.request;

import com.rtms.entity.enums.HealthStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RoutineExamRequest(
        @NotNull(message = "Vui lòng chọn tình trạng sức khỏe.") HealthStatus healthStatus,
        @NotNull(message = "Vui lòng nhập cân nặng.")
        @DecimalMin(value = "50", message = "Cân nặng tối thiểu 50 kg.")
        @DecimalMax(value = "1500", message = "Cân nặng tối đa 1500 kg.")
        @Digits(integer = 4, fraction = 1, message = "Cân nặng chỉ có tối đa một chữ số thập phân.")
        BigDecimal weightKg,
        @Size(max = 1000, message = "Lý do hoặc ghi chú tối đa 1000 ký tự.") String note,
        LocalDate scheduledFor,
        Integer stallId,
        @DecimalMin("0") @Digits(integer = 12, fraction = 0) BigDecimal examFee,
        @Size(max = 50) String injuryLocation,
        List<@NotBlank @Size(max = 50) String> injuryLocations
) {
    public RoutineExamRequest(HealthStatus healthStatus, BigDecimal weightKg, String note,
                              LocalDate scheduledFor, Integer stallId, BigDecimal examFee) {
        this(healthStatus, weightKg, note, scheduledFor, stallId, examFee, null, null);
    }
}
