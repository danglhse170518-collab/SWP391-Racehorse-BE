package com.rtms.entity;

import com.rtms.entity.enums.StallStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;
import lombok.*;

/** Ô chuồng (stalls): thuộc một khu, có một người chăm ngựa, chứa tối đa một ngựa (BR-11). */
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

    @ColumnDefault("true")
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    /** Trạng thái vận hành; đi cùng is_active của luồng nhập chuồng cũ. */
    @Enumerated(EnumType.STRING)
    @ColumnDefault("'AVAILABLE'")
    @Column(nullable = false, length = 20)
    @Builder.Default
    private StallStatus status = StallStatus.AVAILABLE;
}
