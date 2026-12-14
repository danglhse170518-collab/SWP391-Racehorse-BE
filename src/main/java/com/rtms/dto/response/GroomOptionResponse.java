package com.rtms.dto.response;

import com.rtms.entity.User;

/** Một Groom đang hoạt động trong danh sách chọn khi giao việc chuẩn bị ngựa. */
public record GroomOptionResponse(Long id, String fullName) {

    public static GroomOptionResponse from(User groom) {
        return new GroomOptionResponse(groom.getId(), groom.getFullName());
    }
}
