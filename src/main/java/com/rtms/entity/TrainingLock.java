package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Khoá huấn luyện do bác sĩ thú y đặt và gỡ (training_locks). Flow 02 chỉ đọc bảng này; API đặt/gỡ khoá thuộc Flow 03.
 * Đang khoá khi lifted_at còn trống.
 */
@Entity
@Table(name = "training_locks", indexes = @Index(name = "ix_training_locks_horse", columnList = "horse_id, lifted_at"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingLock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id", nullable = false)
    private MedicalRecord record;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "placed_by", nullable = false)
    private User placedBy;

    @Column(name = "placed_at", nullable = false)
    private LocalDateTime placedAt;

    @Column(nullable = false, length = 500)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lifted_by")
    private User liftedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recovery_record_id")
    private MedicalRecord recoveryRecord;

    @Column(name = "lift_reason", length = 500)
    private String liftReason;

    @Column(name = "lifted_at")
    private LocalDateTime liftedAt;
}
