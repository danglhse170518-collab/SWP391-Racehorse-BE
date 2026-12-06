package com.rtms.dto.response;

import com.rtms.entity.OwnerProfile;
import com.rtms.entity.User;

/** complete = đã đủ thông tin để nộp hồ sơ ngựa. */
public record OwnerProfileResponse(String fullName, String email, String phone, String address,
                                   String citizenId, String taxCode, boolean complete) {

    public static OwnerProfileResponse from(User u, OwnerProfile p) {
        return new OwnerProfileResponse(u.getFullName(), u.getEmail(), u.getPhone(),
                p == null ? null : p.getAddress(),
                p == null ? null : p.getCitizenId(),
                p == null ? null : p.getTaxCode(),
                p != null && p.isComplete());
    }
}
