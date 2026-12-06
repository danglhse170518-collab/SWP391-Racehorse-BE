package com.rtms.entity;

import com.rtms.entity.enums.ExamType;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.Severity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Lần khám của ngựa (medical_records). Flow 01 dùng examType = ADMISSION (khám nhập chuồng). */
@Entity
@Table(name = "medical_records")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MedicalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vet_id", nullable = false)
    private User vet;

    /** FK tới incidents (Flow 03, BE2). Khi có entity Incident thì đổi thành @ManyToOne Incident incident. */
    @Column(name = "incident_id")
    private Long incidentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "exam_type", nullable = false, length = 20)
    @Builder.Default
    private ExamType examType = ExamType.ADMISSION;

    @Column(name = "exam_date", nullable = false)
    private LocalDateTime examDate;

    @Column(length = 1000)
    private String symptoms;

    @Column(length = 1000)
    private String diagnosis;

    @Column(name = "injury_location", length = 50)
    private String injuryLocation;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Severity severity;

    @Column(name = "treatment_plan", length = 1000)
    private String treatmentPlan;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status_after", length = 20)
    private HealthStatus healthStatusAfter;

    @Column(name = "fit_for_training")
    private Boolean fitForTraining;

    @Column(name = "approved_for_admission")
    private Boolean approvedForAdmission;

    @Column(name = "exam_fee", precision = 12, scale = 0)
    private BigDecimal examFee;
}
