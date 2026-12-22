package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Phiếu quan sát của Groom. Lưu nhãn gốc để xem lại sau khi bác sĩ đổi chỉ định. */
@Entity
@Table(name = "daily_health_checks", uniqueConstraints = @UniqueConstraint(
        name = "uk_daily_health_horse_date", columnNames = {"horse_id", "check_date"}),
        indexes = @Index(name = "ix_daily_health_groom_date", columnList = "groom_id, check_date"))
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class DailyHealthCheck {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "groom_id", nullable = false)
    private User groom;

    @Column(name = "check_date", nullable = false)
    private LocalDate checkDate;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    @Column(name = "record_id")
    private Long recordId;

    @Column(name = "incident_id")
    private Long incidentId;

    @ElementCollection
    @CollectionTable(name = "daily_health_check_items", joinColumns = @JoinColumn(name = "check_id"))
    @OrderColumn(name = "item_position")
    @BatchSize(size = 50)
    private List<InjuryCheck.Item> items;
}
