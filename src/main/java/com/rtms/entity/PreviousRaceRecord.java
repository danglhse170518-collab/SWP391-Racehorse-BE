package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Cuộc đua ngựa đã chạy trước khi về trung tâm, chủ ngựa khai trong hồ sơ (previous_race_records). */
@Entity
@Table(name = "previous_race_records")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PreviousRaceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @Column(name = "race_name", nullable = false, length = 150)
    private String raceName;

    @Column(name = "race_date", nullable = false)
    private LocalDate raceDate;

    @Column(length = 150)
    private String racecourse;

    /** > 0 nếu có. */
    @Column(name = "distance_m")
    private Integer distanceM;

    /** >= 1 nếu có. */
    @Column(name = "finish_position")
    private Integer finishPosition;

    @Column(name = "prize_amount", precision = 14, scale = 0)
    private BigDecimal prizeAmount;
}
