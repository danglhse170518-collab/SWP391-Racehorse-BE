package com.rtms.entity;

import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Giáo án huấn luyện của một ngựa do Head Trainer lập từ giáo án mẫu (training_plans, BR-12). */
@Entity
@Table(name = "training_plans", indexes = {
        @Index(name = "ix_training_plans_horse_status", columnList = "horse_id, status"),
        @Index(name = "ix_training_plans_trainer", columnList = "trainer_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trainer_id", nullable = false)
    private User trainer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "template_id")
    private TrainingPlanTemplate template;

    /** Giai đoạn của giáo án cũ; null với giáo án tạo từ mẫu không có giai đoạn. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private TrainingPhase phase;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(length = 500)
    private String goal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlanStatus status;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    // ---- bộ thông số riêng của giáo án (sao chép từ mẫu lúc áp dụng; sửa mẫu sau đó không đổi giáo án) ----

    @Column(name = "name", length = 100)
    private String name;

    @Column(name = "min_age_years")
    private Integer minAgeYears;

    @Column(name = "sessions_per_week")
    private Integer sessionsPerWeek;

    @Column(name = "min_distance_m")
    private Integer minDistanceM;

    @Column(name = "max_distance_m")
    private Integer maxDistanceM;

    @Column(name = "light_pct")
    private Integer lightPct;

    @Column(name = "medium_pct")
    private Integer mediumPct;

    @Column(name = "heavy_pct")
    private Integer heavyPct;

    /** true khi Head Trainer đã sửa bộ thông số sau khi áp dụng. */
    @Column(name = "customized", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean customized = false;

    /** Khóa lạc quan; cột có default 0 để dữ liệu cũ không bị null. */
    @Version
    @Column(name = "version", nullable = false, columnDefinition = "bigint default 0")
    @Builder.Default
    private Long version = 0L;

    /** Chép bộ thông số từ mẫu (chỉ các trường đang null nếu {@code onlyMissing}). */
    public void copyParametersFrom(TrainingPlanTemplate t, boolean onlyMissing) {
        if (!onlyMissing || name == null) name = t.getName();
        if (!onlyMissing || minAgeYears == null) minAgeYears = t.getMinAgeYears();
        if (!onlyMissing || sessionsPerWeek == null) sessionsPerWeek = t.getSessionsPerWeek();
        if (!onlyMissing || minDistanceM == null) minDistanceM = t.getMinDistanceM();
        if (!onlyMissing || maxDistanceM == null) maxDistanceM = t.getMaxDistanceM();
        if (!onlyMissing || lightPct == null) lightPct = t.getLightPct();
        if (!onlyMissing || mediumPct == null) mediumPct = t.getMediumPct();
        if (!onlyMissing || heavyPct == null) heavyPct = t.getHeavyPct();
    }
}
