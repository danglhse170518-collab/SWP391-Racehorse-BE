package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Ô chuồng (stalls): thuộc một khu, có một người chăm ngựa phụ trách, chứa tối đa một ngựa (BR-11). */
@Entity
@Table(name = "stalls")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Stall {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "area_id", nullable = false)
    private StableArea area;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groom_id")
    private User groom;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;
}
