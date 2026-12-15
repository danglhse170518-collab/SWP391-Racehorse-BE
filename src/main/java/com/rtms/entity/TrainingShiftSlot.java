package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/**
 * Head Trainer đang giữ một ca của một ngày (training_shift_slots). UNIQUE(shift_date, shift_type) là chỗ phân xử khi
 * hai Head Trainer đặt cùng lúc; số ngựa đã dùng không lưu ở đây mà đếm từ training_sessions.
 */
@Entity
@Table(name = "training_shift_slots", uniqueConstraints = @UniqueConstraint(
        name = "uq_training_shift_slots", columnNames = {"shift_date", "shift_type"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingShiftSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shift_date", nullable = false)
    private LocalDate shiftDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false, length = 20)
    private ShiftType shiftType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trainer_id", nullable = false)
    private User trainer;
}
