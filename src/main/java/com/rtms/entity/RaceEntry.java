package com.rtms.entity;

import com.rtms.entity.enums.RaceEntryStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Lượt đăng ký một ngựa vào một giải: HLV đăng ký, chủ ngựa duyệt, CM nhập kết quả (race_entries, BR-29, BR-30). */
@Entity
@Table(name = "race_entries", indexes = {
        @Index(name = "ix_race_entries_race_status", columnList = "race_id, status"),
        @Index(name = "ix_race_entries_status_registered", columnList = "status, registered_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RaceEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "race_id", nullable = false)
    private Race race;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registered_by", nullable = false)
    private User registeredBy;

    @Column(name = "registered_at")
    private LocalDateTime registeredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RaceEntryStatus status;

    @Column(name = "owner_decided_at")
    private LocalDateTime ownerDecidedAt;

    @Column(name = "owner_note", length = 500)
    private String ownerNote;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "finish_position")
    private Integer finishPosition;

    /** Thời gian về đích dạng m:ss.SS. */
    @Column(name = "finish_time", length = 12)
    private String finishTime;

    @Column(name = "prize_amount", precision = 14, scale = 0)
    private BigDecimal prizeAmount;

    /** Ngựa không về đích (bỏ cuộc, bị loại). */
    @Column(name = "not_finished", nullable = false)
    @Builder.Default
    private boolean notFinished = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "result_entered_by")
    private User resultEnteredBy;

    @Column(name = "result_entered_at")
    private LocalDateTime resultEnteredAt;

    public boolean hasResult() {
        return resultEnteredAt != null;
    }
}
