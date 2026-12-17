package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Một mốc mô phỏng theo thời gian (training_simulation_points), duy nhất theo (run, elapsed_ms). Payload là JSON do FE định dạng. */
@Entity
@Table(name = "training_simulation_points", uniqueConstraints =
        @UniqueConstraint(name = "uq_sim_points_run_elapsed", columnNames = {"run_id", "elapsed_ms"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingSimulationPoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private TrainingSimulationRun run;

    @Column(name = "elapsed_ms", nullable = false)
    private Long elapsedMs;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(columnDefinition = "TEXT")
    private String payload;
}
