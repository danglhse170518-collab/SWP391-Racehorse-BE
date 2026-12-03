package com.rtms.entity;

import com.rtms.entity.enums.CostCategory;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Một khoản chi phí của ngựa, theo đơn giá lúc phát sinh (cost_entries, BR-31). Hoá đơn tháng gom lại. */
@Entity
@Table(name = "cost_entries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CostEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CostCategory category;

    @Column(nullable = false, precision = 14, scale = 0)
    private BigDecimal amount;

    @Column(name = "source_type", length = 30)
    private String sourceType;

    @Column(name = "source_id")
    private Long sourceId;

    @Column(length = 200)
    private String description;

    @Column(name = "cost_date", nullable = false)
    private LocalDate costDate;

    /** Dòng hoá đơn đã tính khoản này (Flow 06); null là chưa tính. */
    @Column(name = "invoice_line_id")
    private Long invoiceLineId;
}
