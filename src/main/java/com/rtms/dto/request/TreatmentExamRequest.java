package com.rtms.dto.request;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TreatmentExamRequest(
        @NotBlank(message = "Vui lòng nhập chẩn đoán hoặc kết luận tái khám.")
        @Size(max = 1000) String diagnosis,
        @Size(max = 2000) String prescription,
        @Size(max = 1000) String treatmentPlan,
        @DecimalMin("50") @DecimalMax("1500") @Digits(integer = 4, fraction = 1) BigDecimal weightKg,
        Boolean recovered,
        @Size(max = 1000) String symptoms,
        @Size(max = 50) String injuryLocation,
        List<@NotBlank @Size(max = 50) String> injuryLocations,
        Severity severity,
        LocalDate followUpDate,
        HealthStatus healthStatus,
        boolean placeLock,
        @Size(max = 500) String lockReason,
        @Size(max = 250, message = "Lưu ý cho người chăm ngựa tối đa 250 ký tự.") String careWarning,
        @PositiveOrZero @Digits(integer = 12, fraction = 0) BigDecimal examFee,
        @Size(max = 50) List<@NotNull @Valid Medicine> medicines,
        @Valid Monitoring monitoring,
        @Size(max = 30) List<@NotBlank @Size(max = 120) String> groomChecklist,
        @Valid Clearance clearance
) {
    public record Clearance(@NotBlank @Size(max = 500) String reason, Long planId,
                            @NotNull @Valid com.rtms.service.InjuryCheckService.Form check) {}

    public record Monitoring(@NotNull com.rtms.entity.TreatmentMonitoringPlan.Mode mode,
                             LocalDate startDate, LocalDate endDate,
                             @Min(1) Integer intervalDays, com.rtms.entity.enums.ShiftType shiftType,
                             @Size(max = 100) String stage, @Size(max = 500) String note) {}

    public record Medicine(@NotNull @Positive Integer supplyId,
                           @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal quantity,
                           @NotBlank @Size(max = 100) String dosage,
                           @NotNull @Positive Integer durationDays,
                           @Size(max = 500) String instructions,
                           /** Số liều mỗi ngày, 1-4 (mặc định 1). */
                           @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(4) Integer dosesPerDay,
                           /** Lượng mỗi liều; để trống = tổng lượng chia đều cho số liều. */
                           @Positive @Digits(integer = 8, fraction = 2) BigDecimal doseQuantity) {

        public Medicine(Integer supplyId, BigDecimal quantity, String dosage, Integer durationDays, String instructions) {
            this(supplyId, quantity, dosage, durationDays, instructions, null, null);
        }
    }

    public record Edit(@Size(max = 1000) String symptoms, @Size(max = 1000) String diagnosis,
                       @Size(max = 1000) String treatmentPlan, @Size(max = 50) String injuryLocation,
                       List<@NotBlank @Size(max = 50) String> injuryLocations,
                       Severity severity, LocalDate followUpDate) {}

    public record Note(@NotBlank @Size(max = 1000) String note) {}
}
