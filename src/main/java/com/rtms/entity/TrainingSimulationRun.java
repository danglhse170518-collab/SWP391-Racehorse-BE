package com.rtms.entity;

import com.rtms.entity.enums.SimulationRunStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/** Một lượt mô phỏng của buổi tập (training_simulation_runs). BE cấp runId; mỗi buổi tối đa một lượt ACTIVE. */
@Entity
@Table(name = "training_simulation_runs", indexes = @Index(name = "ix_sim_runs_session", columnList = "session_id"),
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_sim_runs_run_id", columnNames = "run_id"),
                @UniqueConstraint(name = "uq_sim_runs_active_session", columnNames = "active_session_id")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingSimulationRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private TrainingSession session;

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "writer_user_id", nullable = false)
    private User writer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SimulationRunStatus status;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** Mốc elapsedMs lớn nhất đã lưu; null khi chưa có điểm nào. */
    @Column(name = "last_saved_elapsed_ms")
    private Long lastSavedElapsedMs;

    /** Lần nhận lô gần nhất, dùng để hết hạn run bỏ dở; null khi chưa có lô nào. */
    @Column(name = "last_batch_at")
    private LocalDateTime lastBatchAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    /** Bằng session_id khi ACTIVE, null khi không: unique ở đây chặn hai run ACTIVE của một buổi ngay cả khi tranh chấp. */
    @Column(name = "active_session_id")
    private Long activeSessionId;
}
