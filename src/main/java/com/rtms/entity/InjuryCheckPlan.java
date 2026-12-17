package com.rtms.entity;

import com.rtms.entity.enums.ShiftType;
import jakarta.persistence.*;
import lombok.*;
import java.time.*;
import java.util.*;

@Entity
@Table(name = "injury_check_plans", indexes = @Index(name = "ix_check_plan_case", columnList = "record_id, effective_from"))
@Getter @NoArgsConstructor @AllArgsConstructor @Builder
public class InjuryCheckPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "record_id", nullable = false)
    private MedicalRecord record;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;
    @Column(nullable = false, length = 100)
    private String stage;
    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @Enumerated(EnumType.STRING) @Column(name = "shift_type", nullable = false, length = 16)
    private ShiftType shift;
    @ElementCollection
    @CollectionTable(name = "injury_check_plan_labels", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderColumn(name = "item_position")
    @Column(name = "item_label", nullable = false, length = 120)
    private List<String> labels;
}
