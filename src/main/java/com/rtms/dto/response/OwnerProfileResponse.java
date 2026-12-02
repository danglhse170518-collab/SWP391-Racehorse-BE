package com.rtms.dto.response;

import com.rtms.entity.OwnerProfile;
import com.rtms.entity.User;

/** complete = true khi đủ địa chỉ và CCCD/MST, được phép nộp hồ sơ ngựa (BR-37). */
public record OwnerProfileResponse(Long userId, String fullName, String email, String phone,
                                   String address, String citizenId, String taxCode, boolean complete) {

    public static OwnerProfileResponse of(User u, OwnerProfile p) {
        return new OwnerProfileResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                p == null ? null : p.getAddress(), p == null ? null : p.getCitizenId(),
                p == null ? null : p.getTaxCode(), p != null && p.isComplete());
    }
}
