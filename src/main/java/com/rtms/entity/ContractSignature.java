package com.rtms.entity;

import com.rtms.entity.enums.ContractSignerRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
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
@Table(name = "contract_signatures", uniqueConstraints = {
        @UniqueConstraint(name = "uq_contract_signature_role", columnNames = {"version_id", "signer_role"}),
        @UniqueConstraint(name = "uq_contract_signature_signer", columnNames = {"version_id", "signer_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ContractSignature extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_signature_version"))
    private ContractVersion version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "signer_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_signature_signer"))
    private User signer;

    @Enumerated(EnumType.STRING)
    @Column(name = "signer_role", nullable = false, length = 20)
    private ContractSignerRole signerRole;

    @Column(name = "signer_name", nullable = false, length = 150)
    private String signerName;

    @Lob
    @Column(name = "signature_image", nullable = false, columnDefinition = "LONGBLOB")
    private byte[] signatureImage;

    @Column(name = "signed_at", nullable = false)
    private LocalDateTime signedAt;

    @Column(name = "confirmed_at", nullable = false)
    private LocalDateTime confirmedAt;

    @Column(name = "accepted_terms", nullable = false, columnDefinition = "TEXT")
    private String acceptedTerms;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;
}
