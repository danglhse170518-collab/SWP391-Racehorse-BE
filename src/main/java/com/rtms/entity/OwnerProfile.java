package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Hồ sơ chủ ngựa (owner_profiles), 1-1 với users. Bắt buộc có trước khi nộp hồ sơ ngựa đầu tiên (BR-37). */
@Entity
@Table(name = "owner_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OwnerProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(length = 255)
    private String address;

    @Column(name = "citizen_id", length = 12, unique = true)
    private String citizenId;

    @Column(name = "tax_code", length = 14)
    private String taxCode;

    /** Địa chỉ và (CCCD hoặc mã số thuế) đã đủ để in hoá đơn. */
    public boolean isComplete() {
        boolean hasAddress = address != null && !address.isBlank();
        boolean hasId = (citizenId != null && !citizenId.isBlank()) || (taxCode != null && !taxCode.isBlank());
        return hasAddress && hasId;
    }
}
