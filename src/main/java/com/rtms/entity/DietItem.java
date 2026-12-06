package com.rtms.entity;

import com.rtms.entity.enums.Meal;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Một món trong một bữa của khẩu phần (diet_items). */
@Entity
@Table(name = "diet_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DietItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "diet_plan_id", nullable = false)
    private DietPlan dietPlan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Meal meal;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supply_id", nullable = false)
    private Supply supply;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal quantity;
}
