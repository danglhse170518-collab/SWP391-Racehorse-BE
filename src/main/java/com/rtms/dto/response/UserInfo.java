package com.rtms.dto.response;

import com.rtms.entity.User;
import java.util.List;

public record UserInfo(Long id, String fullName, String email, String phone, String avatarUrl,
                       String role, String roleName, List<String> permissions, boolean mustChangePassword) {

    public static UserInfo from(User u) {
        return new UserInfo(
                u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getAvatarUrl(),
                u.getRole().getCode().name(), u.getRole().getName(),
                u.getRole().getPermissions().stream().map(p -> p.getCode()).sorted().toList(),
                u.isMustChangePassword());
    }
}
