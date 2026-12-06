package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** Tồn kho hiện tại của một vật tư trong một khu (supply_stocks). Số âm nghĩa là lệch kho (BR-27). */
@Entity
@Table(name = "supply_stocks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplyStock {

    @EmbeddedId
    private SupplyStockId id;

    @MapsId("supplyId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supply_id")
    private Supply supply;

    @MapsId("areaId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "area_id")
    private StableArea area;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal quantity;
}
