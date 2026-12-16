package com.rtms.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public final class ContractRequests {

    private ContractRequests() {}

    public record Save(@Positive Long representativeId, @NotNull @Valid Terms terms) {}

    public record Terms(
            @NotBlank @Size(max = 150) String clubName,
            @NotNull LocalDate startsOn,
            @NotNull LocalDate endsOn,
            LocalDate signBy,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal careFee,
            @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal trainingFee,
            @NotBlank @Size(max = 8000) String veterinaryTerms,
            @NotBlank @Size(max = 8000) String paymentTerms,
            @NotBlank @Size(max = 8000) String clubResponsibilities,
            @NotBlank @Size(max = 8000) String ownerResponsibilities,
            @NotBlank @Size(max = 8000) String compensationTerms,
            @NotNull Boolean emergencyConsent,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal emergencyCostLimit,
            @Size(max = 150) String emergencyContactName,
            @Pattern(regexp = "^$|^[+0-9 ()-]{7,30}$") String emergencyContactPhone,
            @NotBlank @Size(max = 8000) String terminationTerms
    ) {}

    public record EmergencyProposal(
            @NotNull Boolean consent,
            @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal costLimit,
            @Size(max = 150) String contactName,
            @Pattern(regexp = "^$|^[+0-9 ()-]{7,30}$") String contactPhone
    ) {}

    public record Revision(
            @NotBlank @Size(max = 500) String reason,
            @Valid EmergencyProposal emergency
    ) {}

    public record Sign(
            @NotNull @Positive Long versionId,
            @NotBlank @Pattern(regexp = "[a-fA-F0-9]{64}") String contentHash,
            @NotBlank @Size(max = 410000) String signaturePng,
            @AssertTrue(message = "Cần xác nhận đã đọc và hiểu trách nhiệm của mình.") boolean acknowledgesResponsibilities,
            @AssertTrue(message = "Cần đồng ý với điều khoản bồi thường.") boolean acceptsCompensation,
            @AssertTrue(message = "Cần đồng ý với nội dung hợp đồng.") boolean acceptsContract
    ) {}
}
