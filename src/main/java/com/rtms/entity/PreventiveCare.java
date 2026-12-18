package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "preventive_care", indexes = @Index(name = "ix_preventive_care_due", columnList = "status, due_date"))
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
    @Column(name = "rest_until")
    private LocalDate restUntil;
    @Column(name = "monitor_until")
    private LocalDate monitorUntil;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by")
    private User completedBy;
}
