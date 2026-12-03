package com.rtms.entity;

import com.rtms.entity.enums.AdmissionStatus;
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "return_reason", length = 500)
    private String returnReason;

    /** Ô chuồng được chọn khi duyệt/nhận ngựa. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reserved_stall_id")
    private Stall reservedStall;

    @Column(name = "arrival_date")
    private LocalDate arrivalDate;

    /** Đã đối chiếu giấy tờ gốc và quét microchip khớp. */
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

    @OneToMany(mappedBy = "admission", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @Builder.Default
    private List<AdmissionDocument> documents = new ArrayList<>();

    public boolean isEditableByOwner() {
        return status == AdmissionStatus.DRAFT || status == AdmissionStatus.RETURNED;
    }
}
