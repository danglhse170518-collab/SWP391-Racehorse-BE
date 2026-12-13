package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
        LocalDate anchor = startDate.with(DayOfWeek.MONDAY);
        // Nếu tuần đầu đã hết các ngày được chọn, tính chu kỳ từ tuần kế tiếp.
        if (shifts.keySet().stream().allMatch(day -> day.compareTo(startDate.getDayOfWeek()) < 0)) {
            anchor = anchor.plusWeeks(1);
        }
        if (ChronoUnit.WEEKS.between(anchor, date) % intervalWeeks != 0) return null;
        return shifts.get(date.getDayOfWeek());
    }
}
