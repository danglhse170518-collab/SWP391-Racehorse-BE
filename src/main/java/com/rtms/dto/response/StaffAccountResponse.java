package com.rtms.dto.response;

import com.rtms.entity.StaffProfile;
import com.rtms.entity.User;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Tài khoản trong màn hình quản lý nhân viên; các trường hồ sơ để null với chủ ngựa. */
public record StaffAccountResponse(Long id, String fullName, String email, String phone, String role, String roleName,
                                   boolean active, boolean mustChangePassword, boolean emailVerified,
                                   LocalDateTime lockedUntil, LocalDateTime createdAt,
                                   String licenseNumber, String specialty, Integer experienceYears,
                                   LocalDate hiredDate, LocalDateTime deactivatedAt) {

    public static StaffAccountResponse from(User u, StaffProfile p) {
        return new StaffAccountResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                u.getRole().getCode().name(), u.getRole().getCode().getDisplayName(),
                u.isActive(), u.isMustChangePassword(), u.isEmailVerified(), u.getLockedUntil(), u.getCreatedAt(),
                p == null ? null : p.getLicenseNumber(), p == null ? null : p.getSpecialty(),
                p == null ? null : p.getExperienceYears(), p == null ? null : p.getHiredDate(),
                p == null ? null : p.getDeactivatedAt());
    }
}
