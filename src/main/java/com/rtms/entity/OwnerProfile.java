package com.rtms.entity;

import jakarta.persistence.*;
import lombok.*;

/** Hồ sơ chủ ngựa (owner_profiles), quan hệ 1-1 với users: địa chỉ, CCCD hoặc mã số thuế. */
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

    @Column(name = "citizen_id", unique = true, length = 12)
    private String citizenId;

    @Column(name = "tax_code", length = 14)
    private String taxCode;

    public boolean isComplete() {
        boolean hasAddress = address != null && !address.isBlank();
        boolean hasIdentity = (citizenId != null && !citizenId.isBlank())
                || (taxCode != null && !taxCode.isBlank());
        return hasAddress && hasIdentity;
    }
}
