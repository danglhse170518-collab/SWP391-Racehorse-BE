package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Dòng kiểm kê: số sổ sách, số đếm được, chênh lệch và lý do (stock_count_items). */
@Entity
@Table(name = "stock_count_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockCountItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_count_id", nullable = false)
    private StockCount stockCount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supply_id", nullable = false)
    private Supply supply;

    @Column(name = "book_quantity", nullable = false, precision = 10, scale = 2)
    private BigDecimal bookQuantity;

    @Column(name = "counted_quantity", nullable = false, precision = 10, scale = 2)
    private BigDecimal countedQuantity;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal difference;

    @Column(length = 200)
    private String reason;
}
