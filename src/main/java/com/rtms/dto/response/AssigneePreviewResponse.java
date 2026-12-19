package com.rtms.dto.response;

import com.rtms.entity.User;

/** Groom sẽ được giao cho ngựa vào một ngày. groom null khi chưa có người chăm đang hoạt động; substitute true khi là người trực thay. */
public record AssigneePreviewResponse(Person groom, boolean substitute, Person primaryGroom) {

    public record Person(Long id, String fullName) {
        public static Person of(User u) {
            return u == null ? null : new Person(u.getId(), u.getFullName());
        }
    }
}
