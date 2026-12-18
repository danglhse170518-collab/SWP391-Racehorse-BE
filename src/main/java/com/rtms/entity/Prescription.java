package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "prescriptions")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Prescription {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id")
    private MedicalRecord record;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supply_id")
    private Supply supply;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal quantity;

    @Column(length = 100)
    private String dosage;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(length = 500)
    private String instructions;

    /** Số liều mỗi ngày (1-4); mỗi liều thành một việc cho thuốc của Groom (BR-21, BR-26). */
    @Column(name = "doses_per_day")
    private Integer dosesPerDay;

    @Column(name = "dose_quantity", precision = 10, scale = 2)
    private java.math.BigDecimal doseQuantity;

    @Column(name = "start_date")
    private java.time.LocalDate startDate;

    @Column(name = "end_date")
    private java.time.LocalDate endDate;

    /**
     * Số giờ uống của ngày bắt đầu đã qua lúc kê đơn. Các liều này dời sang cuối đợt để ngựa uống đủ
     * dosesPerDay x durationDays liều. null (đơn cũ) = 0.
     */
    @Column(name = "skipped_doses")
    private Integer skippedDoses;
}
