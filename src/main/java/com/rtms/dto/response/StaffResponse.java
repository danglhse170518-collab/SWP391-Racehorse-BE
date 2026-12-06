package com.rtms.dto.response;

import com.rtms.entity.User;

import java.time.LocalDateTime;

public record StaffResponse(Long id, String fullName, String email, String phone,
                            String role, String roleName, boolean active, boolean mustChangePassword,
                            LocalDateTime lastLoginAt, LocalDateTime createdAt) {

    public static StaffResponse from(User u) {
        return new StaffResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                u.getRole().getCode().name(), u.getRole().getName(), u.isActive(), u.isMustChangePassword(),
                u.getLastLoginAt(), u.getCreatedAt());
    }
}
