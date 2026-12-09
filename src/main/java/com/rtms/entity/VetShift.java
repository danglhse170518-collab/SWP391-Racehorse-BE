package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "vet_shifts", uniqueConstraints = @UniqueConstraint(
        name = "uq_vet_shift", columnNames = {"vet_id", "shift_date", "shift_type"}),
        indexes = @Index(name = "ix_vet_shift_slot", columnList = "shift_date, shift_type"))
@Getter
@Setter
@NoArgsConstructor
public class VetShift {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vet_id", nullable = false)
    private User vet;

    @Column(name = "shift_date", nullable = false)
    private LocalDate shiftDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false, length = 16)
    private ShiftType shiftType;

    public VetShift(User vet, LocalDate shiftDate, ShiftType shiftType) {
        this.vet = vet;
        this.shiftDate = shiftDate;
        this.shiftType = shiftType;
    }
}
