package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "preventive_care",
        uniqueConstraints = @UniqueConstraint(name = "uq_care_hoof_day", columnNames = {"horse_id", "hoof_check_day"}),
        indexes = @Index(name = "ix_preventive_care_due", columnList = "status, due_date"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PreventiveCare {
    public enum Type { VACCINATION, DEWORMING, FARRIER }
    public enum Status { SCHEDULED, COMPLETED, CANCELED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;
    @Enumerated(EnumType.STRING)
    @Column(name = "care_type", nullable = false, length = 16)
    private Type type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "template_id")
    private PreventiveCareTemplate template;
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private PreventiveCareTemplate.Vaccine vaccine;
    @Column(name = "dose_number")
    private Integer doseNumber;
    @Column(name = "nominal_due_date")
    private LocalDate nominalDueDate;
    @Column(name = "hoof_check_day")
    private LocalDate hoofCheckDay;
    @Column(name = "repeat_every_days")
    private Integer repeatEveryDays;
    @Column(length = 500)
    private String note;
    @Column(name = "standard_interval")
    private Boolean standardInterval;
    @Column(name = "week_reminded_at")
    private LocalDateTime weekRemindedAt;
    @Column(name = "reminded_at")
    private LocalDateTime remindedAt;
    @Column(name = "completed_at")
    private LocalDateTime completedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by")
    private User completedBy;

    /** Khoảng cách tính từ ngày thực hiện, luôn đọc từ mẫu lúc nhận ngựa. */
    public Integer nextIntervalDays() {
        if (template == null) return null;
        return vaccine == null ? template.getDewormingEveryDays() : template.getVaccines().get(vaccine).daysAfter(doseNumber);
    }
}
