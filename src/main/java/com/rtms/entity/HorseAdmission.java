package com.rtms.entity;

import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.QueueReason;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Hồ sơ nhập chuồng (horse_admissions): Draft → Submitted → Returned/Scheduled → Admitted/Rejected (BR-53, BR-54). */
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

    @Column(name = "commitment_version", length = 32)
    private String commitmentVersion;

    @Column(name = "commitment_confirmed_by")
    private Long commitmentConfirmedBy;

    @Column(name = "commitment_confirmed_at")
    private LocalDateTime commitmentConfirmedAt;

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

    /** Ô chuồng được chọn khi duyệt/nhận ngựa. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reserved_stall_id")
    private Stall reservedStall;

    @Column(name = "arrival_date")
    private LocalDate arrivalDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_vet_id")
    private User assignedVet;

    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", length = 16)
    private com.rtms.entity.enums.ShiftType shiftType;

    @Embedded
    private AdmissionRescheduleRequest rescheduleRequest;

    /** Quản lý đã xác nhận đối chiếu giấy tờ gốc. */
    @Column(name = "papers_checked", nullable = false)
    @Builder.Default
    private boolean papersChecked = false;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_record_id")
    private MedicalRecord examRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** BR-56: lúc hỏi chủ ngựa có tiếp tục chờ không (sau 60 ngày trong hàng chờ); null khi chưa hỏi hoặc đã trả lời. */
    @Column(name = "queue_check_sent_at")
    private LocalDateTime queueCheckSentAt;

    /** Lần gần nhất chủ ngựa xác nhận tiếp tục chờ. */
    @Column(name = "queue_confirmed_at")
    private LocalDateTime queueConfirmedAt;

    @OneToMany(mappedBy = "admission", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @Builder.Default
    private List<AdmissionDocument> documents = new ArrayList<>();

    public boolean isEditableByOwner() {
        return status == AdmissionStatus.DRAFT || status == AdmissionStatus.RETURNED;
    }

    public boolean isDossierApproved() {
        // Hồ sơ cũ nộp lại có thể còn reviewedBy của lần trả trước, nhưng ngày duyệt đã được xóa.
        if (status == AdmissionStatus.SUBMITTED) {
            return reviewedBy != null && horse.getRegistrationReviewedAt() != null;
        }
        return status == AdmissionStatus.WAITING_STALL || status == AdmissionStatus.SCHEDULED
                || status == AdmissionStatus.ADMITTED;
    }

    public boolean isWaitingForStaffAfterExam() {
        return status == AdmissionStatus.WAITING_STALL && queueReason == QueueReason.NO_STAFF
                && papersChecked && examRecord != null && Boolean.TRUE.equals(examRecord.getApprovedForAdmission());
    }
}
