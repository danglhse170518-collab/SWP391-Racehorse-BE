package com.rtms.entity;

import com.rtms.entity.enums.SessionIntensity;
import com.rtms.entity.enums.SessionStatus;
import com.rtms.entity.enums.ShiftType;
import com.rtms.entity.enums.Surface;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Một buổi tập trong giáo án: ngày, cự ly, mặt sân, cường độ, Groom, trạng thái và đánh giá (training_sessions). */
@Entity
@Table(name = "training_sessions", indexes = {
        @Index(name = "ix_training_sessions_plan_date", columnList = "plan_id, session_date"),
        @Index(name = "ix_training_sessions_date_status", columnList = "session_date, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TrainingSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private TrainingPlan plan;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Column(name = "start_time")
    private LocalTime startTime;

    /** Giờ kết thúc dự kiến; null ở buổi cũ tạo trước khi có cột này. */
    @Column(name = "end_time")
    private LocalTime endTime;

    /** Ca đặt (sáng/chiều); null ở buổi cũ tạo trước khi có đặt theo ca. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ShiftType shift;

    @Column(name = "distance_m", nullable = false)
    private Integer distanceM;

    @Column(length = 100)
    private String volume;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Surface surface;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SessionIntensity intensity;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groom_id")
    private User groom;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private SessionStatus status;

    /** 1-5, chỉ có sau khi Head Trainer đánh giá (BR-18). */
    @JdbcTypeCode(SqlTypes.TINYINT)
    private Integer rating;

    @Column(name = "trainer_comment", length = 1000)
    private String trainerComment;

    @Column(name = "evaluated_at")
    private LocalDateTime evaluatedAt;

    /** Lúc buổi tập được đánh dấu Đã tập: mốc tính hạn 24h nhập chỉ số và 48h đánh giá. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    /** Người huỷ; null khi hệ thống tự huỷ (khoá huấn luyện, chấn thương, đổi HLV). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "canceled_by")
    private User canceledBy;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @jakarta.persistence.OrderBy("id ASC")
    @Builder.Default
    private List<SessionVideo> videos = new ArrayList<>();
}
