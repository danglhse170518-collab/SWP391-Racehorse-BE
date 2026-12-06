package com.rtms.entity;

import com.rtms.entity.enums.SupplyCategory;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Danh mục thức ăn, thuốc, dụng cụ (supplies): đơn vị, đơn giá, mức tồn tối thiểu. */
@Entity
@Table(name = "supplies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Supply {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SupplyCategory category;

    @Column(nullable = false, length = 20)
    private String unit;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 0)
    private BigDecimal unitPrice;

    @Column(name = "min_level", precision = 10, scale = 2)
    private BigDecimal minLevel;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;
}
