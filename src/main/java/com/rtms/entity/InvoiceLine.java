package com.rtms.entity;

import com.rtms.entity.enums.InvoiceLineType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Một dòng hoá đơn: một khoản chi phí của ngựa, hoặc dòng điều chỉnh có lý do (invoice_lines). */
@Entity
@Table(name = "invoice_lines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "horse_id")
    private Horse horse;

    @Enumerated(EnumType.STRING)
    @Column(name = "line_type", nullable = false, length = 20)
    private InvoiceLineType lineType;

    @Column(length = 255)
    private String description;

    @Column(nullable = false, precision = 14, scale = 0)
    private BigDecimal amount;

    @Column(name = "adjustment_reason", length = 500)
    private String adjustmentReason;
}
