package com.rtms.entity;

import com.rtms.entity.enums.ServicePackage;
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

    /** Giai đoạn cũ; null với mẫu mới (không còn bắt buộc chọn giai đoạn). */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private TrainingPhase phase;

    /** Gói dịch vụ của mẫu; null = mẫu cũ chưa chọn gói (chưa áp dụng được). */
    @Enumerated(EnumType.STRING)
    @Column(name = "service_package", length = 20)
    private ServicePackage servicePackage;

    /** Mẫu hồi phục: giáo án đầu tiên sau khi gỡ khoá huấn luyện phải dùng mẫu này (BR-61). */
    @Column(name = "recovery", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean recovery = false;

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

    /** Khóa lạc quan; cột có default 0 để dữ liệu cũ không bị null. */
    @Version
    @Column(name = "version", nullable = false, columnDefinition = "bigint default 0")
    @Builder.Default
    private Long version = 0L;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    /** Mẫu do hệ thống nạp lần đầu (vẫn sửa được). */
    @Column(name = "system_default", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean systemDefault = false;
}
