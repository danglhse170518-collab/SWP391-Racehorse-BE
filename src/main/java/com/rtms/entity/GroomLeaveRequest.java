package com.rtms.entity;

import com.rtms.entity.enums.CoverageMode;
import com.rtms.entity.enums.GroomLeaveStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Groom báo nghỉ; Manager duyệt và bố trí người trực thay cho từng ngựa. */
@Entity
@Table(name = "groom_leave_requests", indexes = @Index(name = "ix_groom_leave_groom", columnList = "groom_id, status"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GroomLeaveRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groom_id", nullable = false)
    private User groom;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    /** Trống: chưa biết ngày quay lại. Khi đã quay lại là ngày nghỉ cuối cùng. */
    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GroomLeaveStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private CoverageMode mode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "returned_at")
    private LocalDateTime returnedAt;
}
