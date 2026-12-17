package com.rtms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdmissionRescheduleRequest {
    public enum Status {
        PENDING, APPROVED, DECLINED, CLOSED
    }

    @Column(name = "reschedule_request_reason", length = 500)
    private String reason;

    @Column(name = "reschedule_requested_at")
    private LocalDateTime requestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "reschedule_request_status", length = 16)
    private Status status;

    @Column(name = "reschedule_resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "reschedule_resolution_reason", length = 500)
    private String resolutionReason;

    public AdmissionRescheduleRequest(String reason, LocalDateTime requestedAt) {
        this.reason = reason;
        this.requestedAt = requestedAt;
        this.status = Status.PENDING;
    }

    public void resolve(Status status, LocalDateTime resolvedAt, String resolutionReason) {
        this.status = status;
        this.resolvedAt = resolvedAt;
        this.resolutionReason = resolutionReason;
    }
}
