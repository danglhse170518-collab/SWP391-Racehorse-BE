package com.rtms.entity;

import com.rtms.entity.enums.Surface;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Giải đua do Club Manager khai báo (races). */
@Entity
@Table(name = "races")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Race {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 150)
    private String organizer;

    @Column(name = "race_date", nullable = false)
    private LocalDateTime raceDate;

    @Column(nullable = false, length = 200)
    private String location;

    @Column(name = "distance_m", nullable = false)
    private Integer distanceM;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Surface surface;

    /** Hạng của giải, chỉ để hiển thị: ngựa chưa có hạng để so sánh. */
    @Column(name = "race_class", length = 20)
    private String raceClass;

    @Column(name = "min_age")
    private Integer minAge;

    @Column(name = "max_age")
    private Integer maxAge;

    @Column(name = "entry_fee", nullable = false, precision = 12, scale = 0)
    private BigDecimal entryFee;

    @Column(name = "registration_deadline", nullable = false)
    private LocalDateTime registrationDeadline;
}
