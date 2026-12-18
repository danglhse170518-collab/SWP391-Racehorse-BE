package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import java.time.LocalDate;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "injury_checks", indexes = @Index(name = "ix_injury_check_horse_time", columnList = "horse_id, checked_at"))
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class InjuryCheck {
    public enum Finding { NORMAL, ABNORMAL, NOT_ASSESSED }
    public enum Decision { CONTINUE_MONITORING, REQUEST_REVIEW, READY_FOR_CLEARANCE }

    @Embeddable
    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class Item {
        @Column(name = "item_label", nullable = false, length = 120)
        private String label;
        @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
        private Finding finding;
        @Column(name = "item_note", length = 500)
        private String note;
    }

    @ElementCollection
    @CollectionTable(name = "injury_check_items", joinColumns = @JoinColumn(name = "check_id"))
    @OrderColumn(name = "item_position")
    @Builder.Default
    private java.util.List<Item> items = new java.util.ArrayList<>();

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vet_id", nullable = false)
    private User vet;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "training_lock_id")
    private TrainingLock trainingLock;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    private InjuryCheckPlan plan;
    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    // checkedAt is always the server time of entry. Only late entries need a different slot.
    @Column(name = "supplement_date")
    private LocalDate supplementDate;
    @Enumerated(EnumType.STRING) @Column(name = "supplement_shift", length = 16)
    private ShiftType supplementShift;

    public LocalDate checkDate() {
        return supplementDate == null ? checkedAt.toLocalDate() : supplementDate;
    }

    public ShiftType checkShift() {
        return supplementShift == null ? ShiftType.of(checkedAt.toLocalTime()) : supplementShift;
    }

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Finding appetite;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Finding behavior;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Finding injurySite;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Finding discomfort;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Finding mobility;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private Decision decision;
    @Column(nullable = false, length = 1000)
    private String note;
}
