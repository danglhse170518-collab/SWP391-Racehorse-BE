package com.rtms.entity;

import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.entity.enums.CareTaskType;
import com.rtms.entity.enums.Meal;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Việc chăm sóc trong ngày của một ngựa, giao cho Groom của ô chuồng (care_tasks, BR-26). */
@Entity
@Table(name = "care_tasks", indexes = {
        @Index(name = "ix_care_tasks_date_status", columnList = "task_date, status"),
        @Index(name = "ix_care_tasks_groom_date", columnList = "groom_id, task_date")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CareTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "groom_id")
    private User groom;

    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false, length = 20)
    private CareTaskType taskType;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Meal meal;

    @Column(name = "task_date", nullable = false)
    private LocalDate taskDate;

    /** Giờ phải xong; quá 60 phút thì nhắc (BR-26). */
    @Column(name = "due_time")
    private LocalTime dueTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CareTaskStatus status;

    @Column(name = "done_at")
    private LocalDateTime doneAt;

    @Column(name = "variance_reason", length = 200)
    private String varianceReason;

    @Column(name = "groom_note", length = 500)
    private String groomNote;

    /** Đơn thuốc sinh ra việc cho thuốc (prescriptions thuộc Flow 03). */
    @Column(name = "prescription_id")
    private Long prescriptionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    /** Lúc đã nhắc Groom và báo Club Manager việc quá hạn, để không nhắc lặp. */
    @Column(name = "reminded_at")
    private LocalDateTime remindedAt;

    @OneToMany(mappedBy = "careTask", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<CareTaskItem> items = new ArrayList<>();
}
