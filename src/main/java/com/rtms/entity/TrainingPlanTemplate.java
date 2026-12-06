package com.rtms.entity;

import com.rtms.entity.enums.TrainingPhase;
import jakarta.persistence.*;
import lombok.*;

/** Giáo án mẫu của một giai đoạn: tuổi tối thiểu, số buổi/tuần, khoảng cự ly, tỷ lệ Nhẹ/Vừa/Nặng (training_plan_templates). */
@Entity
@Table(name = "training_plan_templates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingPlanTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TrainingPhase phase;

    @Column(nullable = false, length = 100, unique = true)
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

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;
}
