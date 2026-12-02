package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Lịch sử ngựa ở ô chuồng nào, từ lúc nào đến lúc nào, ai chuyển và lý do (stall_assignments). */
@Entity
@Table(name = "stall_assignments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StallAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stall_id")
    private Stall stall;

    @Column(name = "moved_in_at", nullable = false)
    private LocalDateTime movedInAt;

    @Column(name = "moved_out_at")
    private LocalDateTime movedOutAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "moved_by")
    private User movedBy;

    @Column(nullable = false, length = 200)
    private String reason;
}
