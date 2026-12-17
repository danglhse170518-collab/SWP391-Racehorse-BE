package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

@Entity
@Table(name = "routine_exam_plans")
@Getter
@Setter
@NoArgsConstructor
public class RoutineExamPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "area_id", nullable = false, unique = true)
    private StableArea area;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "updated_on", nullable = false)
    private LocalDate updatedOn;

    @Column(name = "interval_weeks", nullable = false)
    private int intervalWeeks;

    // Mỗi ngựa chỉ có một phiếu định kỳ theo lịch trong ngày.
    @ElementCollection
    @CollectionTable(name = "routine_exam_plan_days", joinColumns = @JoinColumn(name = "plan_id"))
    @MapKeyColumn(name = "day_of_week", length = 16)
    @MapKeyEnumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private Map<DayOfWeek, ShiftType> shifts = new EnumMap<>(DayOfWeek.class);

    public ShiftType shiftOn(LocalDate date) {
        if (date.isBefore(startDate) || date.isBefore(updatedOn)) return null;
        if (date.getDayOfWeek() != DayOfWeek.MONDAY) return null;
        return shifts.getOrDefault(DayOfWeek.MONDAY, ShiftType.MORNING);
    }
}
