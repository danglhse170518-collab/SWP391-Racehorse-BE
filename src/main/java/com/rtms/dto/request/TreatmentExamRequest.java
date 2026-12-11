package com.rtms.dto.request;

import com.rtms.entity.enums.Severity;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TreatmentExamRequest(
        @NotBlank(message = "Vui lòng nhập chẩn đoán hoặc kết luận tái khám.")
        @Size(max = 1000) String diagnosis,
        @Size(max = 2000) String prescription,
        @Size(max = 1000) String treatmentPlan,
        @DecimalMin("50") @DecimalMax("1500") @Digits(integer = 4, fraction = 1) BigDecimal weightKg,
        @NotNull Boolean recovered,
        @Size(max = 1000) String symptoms,
        @Size(max = 50) String injuryLocation,
        Severity severity,
        @FutureOrPresent LocalDate followUpDate
) {}
