package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/** Một lượt khám theo khu. Các phiếu của từng ngựa vẫn lưu ở medical_records. */
@Entity
@Table(name = "routine_exam_rounds", uniqueConstraints = @UniqueConstraint(
        name = "uq_routine_round_date_area", columnNames = {"scheduled_for", "area_id"}))
@Getter
@Setter
@NoArgsConstructor
public class RoutineExamRound {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "area_id", nullable = false)
    private StableArea area;

    @Column(name = "scheduled_for", nullable = false)
    private LocalDate scheduledFor;

    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false, length = 16)
    private ShiftType shiftType;

    public RoutineExamRound(StableArea area, LocalDate scheduledFor, ShiftType shiftType) {
        this.area = area;
        this.scheduledFor = scheduledFor;
        this.shiftType = shiftType;
    }
}
