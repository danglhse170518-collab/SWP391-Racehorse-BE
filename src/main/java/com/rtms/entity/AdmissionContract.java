package com.rtms.entity;

import com.rtms.entity.enums.ContractStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "contracts",
        uniqueConstraints = @UniqueConstraint(name = "uq_admission_contract", columnNames = "admission_id"),
        indexes = @Index(name = "ix_admission_contract_owner_status", columnList = "owner_id, status"))
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class AdmissionContract extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_contract_admission"))
    private HorseAdmission admission;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_contract_owner"))
    private User owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "representative_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_contract_representative"))
    private User representative;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContractStatus status;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "revision_reason", length = 500)
    private String revisionReason;

    @Lob
    @Column(name = "revision_proposal_json", columnDefinition = "LONGTEXT")
    private String revisionProposalJson;

    @Column(name = "signed_at")
    private LocalDateTime signedAt;
}
