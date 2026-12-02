package com.rtms.entity;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Hồ sơ ngựa (horses). Ngựa mới nộp hồ sơ ở trạng thái PENDING_ADMISSION, chỉ thành ACTIVE khi được nhận.
 * Ngựa bố/mẹ ngoài câu lạc bộ lưu với external = true, không có chủ, không có chuồng (BR-07).
 */
@Entity
@Table(name = "horses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Horse extends BaseEntity {

    /** HR-0001, HR-0002… sinh tự động sau khi lưu (BR-06). */
    @Column(unique = true, length = 10)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private HorseSex sex;

    @Column(length = 50)
    private String color;

    /** 15 chữ số, duy nhất. Ngựa ngoài có thể không có. */
    @Column(name = "microchip_id", unique = true, length = 15)
    private String microchipId;

    @Column(name = "registration_no", length = 30)
    private String registrationNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sire_id")
    private Horse sire;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dam_id")
    private Horse dam;

    @Column(name = "is_external", nullable = false)
    @Builder.Default
    private boolean external = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stall_id")
    private Stall stall;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", length = 20)
    private HealthStatus healthStatus;

    @Column(name = "is_training_locked", nullable = false)
    @Builder.Default
    private boolean trainingLocked = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "life_status", nullable = false, length = 20)
    private LifeStatus lifeStatus;

    /** Ngày nhận vào chuồng: mọi chi phí tính từ ngày này (BR-55). */
    @Column(name = "admitted_at")
    private LocalDate admittedAt;
}
