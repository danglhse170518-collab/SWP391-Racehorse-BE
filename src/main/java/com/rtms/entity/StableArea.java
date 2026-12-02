package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Khu chuồng (stable_areas). Một khu đặc biệt là kho thuốc. */
@Entity
@Table(name = "stable_areas")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StableArea {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(length = 255)
    private String description;

    @Column(name = "is_medicine_store", nullable = false)
    @Builder.Default
    private boolean medicineStore = false;
}
