package com.rtms.entity;

import com.rtms.entity.enums.HealthStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;

/**
 * Bệnh án / lần khám (medical_records).
 * Lưu kết quả khám nhập chuồng và kiểm tra sức khỏe định kỳ.
 */
@Entity
@Table(name = "medical_records", uniqueConstraints = @UniqueConstraint(
        name = "uk_medical_record_horse_routine_date", columnNames = {"horse_id", "routine_scheduled_for"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MedicalRecord {

    public enum ExamType { ADMISSION, FOLLOW_UP, INCIDENT, ROUTINE }

    @Enumerated(EnumType.STRING)
    @Column(name = "exam_type", nullable = false)
    @Builder.Default
    private ExamType examType = ExamType.ADMISSION;

    @Column(name = "approved_for_admission")
    private Boolean approvedForAdmission;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vet_id", nullable = false)
    private User vet;

    @Column(name = "exam_date", nullable = false)
    private LocalDateTime examDate;

    @Column(length = 1000)
    private String symptoms;

    @Column(length = 1000)
    private String diagnosis;

    @Column(name = "injury_location", length = 50)
    private String injuryLocation;

    @Column(length = 20)
    private String severity;

    @Column(name = "treatment_plan", length = 1000)
    private String treatmentPlan;

    @Column(length = 2000)
    private String prescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status_after", length = 20)
    private HealthStatus healthStatusAfter;

    /** Khám nhập chuồng: ngựa có đủ sức khoẻ để tập luyện không. */
    @Column(name = "fit_for_training")
    private Boolean fitForTraining;

    @Column(name = "exam_fee", precision = 14, scale = 0)
    private BigDecimal examFee;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    @Column(name = "routine_scheduled_for")
    private LocalDate routineScheduledFor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "routine_stall_id")
    private Stall routineStall;
}
