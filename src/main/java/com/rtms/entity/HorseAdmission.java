package com.rtms.entity;

import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.QueueReason;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Hồ sơ nhập chuồng của một ngựa (horse_admissions): trạng thái, duyệt, hàng chờ ô chuồng, ô giữ chỗ,
 * ngày đến, đối chiếu giấy tờ và microchip, kết quả khám nhập chuồng (cờ không đủ sức khoẻ), quyết định, huỷ.
 */
@Entity
@Table(name = "horse_admissions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HorseAdmission extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AdmissionStatus status;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "return_reason", length = 500)
    private String returnReason;

    @Column(name = "queued_at")
    private LocalDateTime queuedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "queue_reason", length = 20)
    private QueueReason queueReason;

    @Column(name = "skip_reason", length = 500)
    private String skipReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reserved_stall_id")
    private Stall reservedStall;

    @Column(name = "arrival_date")
    private LocalDate arrivalDate;

    @Column(name = "papers_checked", nullable = false)
    @Builder.Default
    private boolean papersChecked = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_record_id")
    private MedicalRecord examRecord;

    @Column(name = "not_fit", nullable = false)
    @Builder.Default
    private boolean notFit = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @OneToMany(mappedBy = "admission", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @Builder.Default
    private List<AdmissionDocument> documents = new ArrayList<>();

    public boolean isEditableByOwner() {
        return status == AdmissionStatus.DRAFT || status == AdmissionStatus.RETURNED;
    }
}
