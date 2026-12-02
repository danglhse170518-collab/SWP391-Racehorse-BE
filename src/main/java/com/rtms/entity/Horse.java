package com.rtms.entity;

import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.HorseBreed;
import com.rtms.entity.enums.HorseSex;
import com.rtms.entity.enums.LifeStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Hồ sơ ngựa (horses). Ngựa mới khai báo ở trạng thái PENDING_ADMISSION, chỉ thành ACTIVE khi được nhận (BR-54).
 * Ngựa bố/mẹ ngoài câu lạc bộ lưu với external = true: không chủ, không chuồng (BR-07).
 */
@Entity
@Table(name = "horses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Horse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** HR-0001, HR-0002… (BR-06). Cột NOT NULL nên lúc thêm mới dùng mã tạm, đổi thành HR-xxxx ngay sau khi có id. */
    @Column(nullable = false, unique = true, length = 10)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    /** Đường dẫn ảnh đã lưu; chuỗi rỗng khi chưa tải ảnh (ngựa ngoài không có ảnh). */
    @Column(name = "photo_url", nullable = false, length = 500)
    @Builder.Default
    private String photoUrl = "";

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stall_id")
    private Stall stall;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    /** Tiền sử bệnh chủ ngựa khai, bác sĩ thú y đọc trước khi khám nhập chuồng (BR-53). */
    @Column(name = "declared_medical_history", length = 1000)
    private String declaredMedicalHistory;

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

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Các cuộc đua trước khi về trung tâm, chủ ngựa khai trong hồ sơ. */
    @OneToMany(mappedBy = "horse", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("raceDate DESC")
    @Builder.Default
    private List<PreviousRaceRecord> previousRaces = new ArrayList<>();

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public boolean hasPhoto() {
        return photoUrl != null && !photoUrl.isBlank();
    }
}
