package com.rtms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Khoá chính của supply_stocks: (supply_id, area_id). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SupplyStockId implements Serializable {

    @Column(name = "supply_id")
    private Integer supplyId;

    @Column(name = "area_id")
    private Integer areaId;
}
