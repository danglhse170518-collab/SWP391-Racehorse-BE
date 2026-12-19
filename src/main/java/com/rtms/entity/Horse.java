package com.rtms.entity;

import com.rtms.entity.enums.DepartureType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.entity.enums.ServicePackage;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Hồ sơ ngựa (horses): mã, phả hệ, chủ, ô chuồng, sức khoẻ, HLV và bác sĩ phụ trách, trạng thái vòng đời.
 * Ngựa bố/mẹ ngoài câu lạc bộ lưu với external = true, lifeStatus = EXTERNAL (BR-07).
 */
@Entity
@Table(name = "horses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Horse extends BaseEntity {

    /** HR-0001, HR-0002… (BR-06). */
    @Column(unique = true, length = 10)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "photo_url", length = 500)
    private String photoUrl;

    @Column(length = 255)
    private String photoPublicId;

    @Column(nullable = false)
    @Builder.Default
    private boolean deleted = false;

    @Enumerated(EnumType.STRING)
    @Column(length = 50)
    private HorseBreed breed;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private HorseSex sex;

    @Column(length = 50)
    private String color;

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

    /** HLV trưởng phụ trách. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trainer_id")
    private User trainer;

    /** Bác sĩ thú y phụ trách. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vet_id")
    private User vet;

    /** Groom chính chăm ngựa (tối đa 2 ngựa mỗi Groom). Trống: lấy Groom của ô chuồng (dữ liệu cũ). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groom_id")
    private User groom;

    /** Mỗi ô chuồng chứa tối đa một ngựa (unique). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stall_id", unique = true)
    private Stall stall;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    @Column(name = "declared_medical_history", length = 1000)
    private String declaredMedicalHistory;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", length = 20)
    private HealthStatus healthStatus;

    @Column(name = "treatment_follow_up")
    private Boolean treatmentFollowUp;

    @Column(name = "is_training_locked", nullable = false)
    @Builder.Default
    private boolean trainingLocked = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "life_status", nullable = false, length = 20)
    private LifeStatus lifeStatus;

    /** Null ở dữ liệu cũ được coi là hồ sơ đã có trước luồng duyệt. */
    @Enumerated(EnumType.STRING)
    @Column(name = "registration_status", length = 20)
    private HorseRegistrationStatus registrationStatus;

    @Column(name = "registration_submitted_at")
    private LocalDateTime registrationSubmittedAt;

    @Column(name = "registration_review_reason", length = 500)
    private String registrationReviewReason;

    @Column(name = "registration_reviewed_at")
    private LocalDateTime registrationReviewedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "registration_reviewed_by")
    private User registrationReviewedBy;

    @Column(name = "admitted_at")
    private LocalDate admittedAt;

    @Column(name = "departed_at")
    private LocalDate departedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "departure_type", length = 20)
    private DepartureType departureType;

    @Column(name = "departure_note", length = 500)
    private String departureNote;

    /** Gói dịch vụ (Cơ bản / Nâng cao); null ở ngựa nhận trước khi có gói = Nâng cao. */
    @Enumerated(EnumType.STRING)
    @Column(name = "service_package", length = 20)
    private ServicePackage servicePackage;

    /**
     * Hạn chủ ngựa chọn gói và thanh toán tháng đầu sau khi được nhận vào CLB; null khi đã trả hoặc ngựa nhận trước
     * khi có quy định này. Quá hạn chưa trả thì hệ thống hủy ngựa khỏi CLB (DepartureType.UNPAID).
     */
    @Column(name = "package_due_date")
    private java.time.LocalDate packageDueDate;

    /** Đã trả tháng đầu của đợt nhập hiện tại: không còn hạn thanh toán chờ xử lý (ngựa cũ không có hạn coi như đã trả). */
    public boolean isInitialPackagePaid() {
        return packageDueDate == null;
    }

    public ServicePackage effectivePackage() {
        return servicePackage == null ? ServicePackage.ADVANCED : servicePackage;
    }
}
