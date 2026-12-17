package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.*;
import java.time.*;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "treatment_monitoring_plans")
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class TreatmentMonitoringPlan {
    public enum Mode { NONE, DAILY, INTERVAL, APPOINTMENT }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id", nullable = false, unique = true)
    private MedicalRecord record;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16)
    private Mode mode;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer intervalDays;
    @Enumerated(EnumType.STRING) @Column(length = 16)
    private ShiftType shiftType;
    @Column(length = 100)
    private String stage;
    @Column(length = 500)
    private String note;

    public boolean recurring() {
        return mode == Mode.DAILY || mode == Mode.INTERVAL;
    }

    public boolean scheduled(LocalDate date) {
        return recurring() && !date.isBefore(startDate) && !date.isAfter(endDate)
                && date.getDayOfWeek() != DayOfWeek.SUNDAY
                && ChronoUnit.DAYS.between(startDate, date) % intervalDays == 0;
    }
}
