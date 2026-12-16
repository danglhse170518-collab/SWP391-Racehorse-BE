package com.rtms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.time.LocalDate;

@Embeddable
public record ContractTerms(
        @Column(name = "club_name", nullable = false, length = 200)
        String clubName,
        @Column(name = "starts_on", nullable = false)
        LocalDate startsOn,
        @Column(name = "ends_on", nullable = false)
        LocalDate endsOn,
        @Column(name = "sign_by")
        LocalDate signBy,
        @Column(name = "care_fee", nullable = false, precision = 16, scale = 2)
        BigDecimal careFee,
        @Column(name = "training_fee", nullable = false, precision = 16, scale = 2)
        BigDecimal trainingFee,
        @Column(name = "veterinary_terms", nullable = false, columnDefinition = "TEXT")
        String veterinaryTerms,
        @Column(name = "payment_terms", nullable = false, columnDefinition = "TEXT")
        String paymentTerms,
        @Column(name = "club_responsibilities", nullable = false, columnDefinition = "TEXT")
        String clubResponsibilities,
        @Column(name = "owner_responsibilities", nullable = false, columnDefinition = "TEXT")
        String ownerResponsibilities,
        @Column(name = "compensation_terms", nullable = false, columnDefinition = "TEXT")
        String compensationTerms,
        @Column(name = "emergency_consent", nullable = false)
        boolean emergencyConsent,
        @Column(name = "emergency_cost_limit", precision = 16, scale = 2)
        BigDecimal emergencyCostLimit,
        @Column(name = "emergency_contact_name", length = 150)
        String emergencyContactName,
        @Column(name = "emergency_contact_phone", length = 30)
        String emergencyContactPhone,
        @Column(name = "termination_terms", nullable = false, columnDefinition = "TEXT")
        String terminationTerms
) {}
