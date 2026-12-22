package com.rtms.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Thông báo rút ngựa của chủ. Ngày bàn giao thực tế vẫn lưu ở horses.departed_at. */
@Entity
@Table(name = "horse_withdrawal_requests", indexes = {
        @Index(name = "ix_withdrawal_horse", columnList = "horse_id, status"),
        @Index(name = "ix_withdrawal_owner", columnList = "owner_id, status"),
        @Index(name = "ix_withdrawal_due", columnList = "status, withdrawal_date")})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HorseWithdrawal {
    public enum Status { PENDING, CANCELLED, COMPLETED, CLOSED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "withdrawal_date", nullable = false)
    private LocalDate withdrawalDate;

    @Column(length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    public HorseWithdrawal(Horse horse, LocalDateTime requestedAt, LocalDate withdrawalDate, String reason) {
        this.horse = horse;
        this.owner = horse.getOwner();
        this.requestedAt = requestedAt;
        this.withdrawalDate = withdrawalDate;
        this.reason = reason;
        this.status = Status.PENDING;
    }

    public void close(Status outcome, LocalDateTime now) {
        if (status != Status.PENDING || outcome == Status.PENDING) {
            throw new IllegalStateException("Yêu cầu rút ngựa không hợp lệ.");
        }
        status = outcome;
        closedAt = now;
    }
}
