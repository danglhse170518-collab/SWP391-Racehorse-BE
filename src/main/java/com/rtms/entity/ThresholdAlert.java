package com.rtms.entity;

import com.rtms.entity.enums.AlertMetric;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cảnh báo khi chỉ số sinh tồn vượt ngưỡng của trung tâm và người xử lý (threshold_alerts, BR-17). */
@Entity
@Table(name = "threshold_alerts", indexes = @Index(name = "ix_threshold_alerts_horse", columnList = "horse_id, handled_at"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ThresholdAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vital_sign_id", nullable = false)
    private VitalSign vitalSign;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AlertMetric metric;

    /** Dấu ` để tên cột không đụng từ khoá VALUE của H2/MySQL. */
    @Column(name = "`value`", nullable = false, precision = 6, scale = 1)
    private BigDecimal value;

    @Column(name = "`threshold`", nullable = false, precision = 6, scale = 1)
    private BigDecimal threshold;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by")
    private User handledBy;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    /** Null cho cảnh báo tự động, bao gồm dữ liệu trước V32. */
    @Column(name = "created_by")
    private Long createdBy;
}
