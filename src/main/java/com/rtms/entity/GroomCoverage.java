package com.rtms.entity;

import com.rtms.entity.enums.CoverageMode;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Một Groom trực thay Groom chính của một ngựa từ startDate đến endDate (trống: đến khi Groom chính quay lại).
 * Kết thúc sớm thì endDate là ngày trước khi Groom chính quay lại; endDate trước startDate nghĩa là đã hủy.
 */
@Entity
@Table(name = "groom_coverages", indexes = {
        @Index(name = "ix_groom_coverage_horse", columnList = "horse_id, start_date"),
        @Index(name = "ix_groom_coverage_substitute", columnList = "substitute_id, start_date")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroomCoverage {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "primary_groom_id")
    private User primaryGroom;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "substitute_id", nullable = false)
    private User substitute;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CoverageMode mode;

    @Column(nullable = false, length = 500)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "approved_by", nullable = false)
    private User approvedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "leave_id")
    private GroomLeaveRequest leave;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ended_by")
    private User endedBy;
}
