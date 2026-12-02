package com.rtms.entity;

import com.rtms.entity.enums.HealthStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Lần khám của ngựa (medical_records). Flow 01 dùng cho lần khám nhập chuồng. */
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

    @Column(name = "exam_date", nullable = false)
    private LocalDateTime examDate;

    @Column(length = 1000)
    private String symptoms;

    @Column(length = 1000)
    private String diagnosis;

    @Column(name = "treatment_plan", length = 1000)
    private String treatmentPlan;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status_after", length = 20)
    private HealthStatus healthStatusAfter;

    @Column(name = "exam_fee", precision = 12, scale = 0)
    private BigDecimal examFee;
}
