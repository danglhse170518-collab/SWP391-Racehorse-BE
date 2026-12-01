package com.rtms.config.security;

import com.rtms.entity.enums.RoleCode;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** The authenticated principal built from a validated JWT. */
public record AuthUser(Long id, String email, RoleCode role, Set<String> permissions,
                       boolean mustChangePassword, String tokenId, java.time.Instant tokenExpiresAt) {

    public Collection<? extends GrantedAuthority> authorities() {
        List<GrantedAuthority> list = new ArrayList<>();
        list.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        permissions.forEach(p -> list.add(new SimpleGrantedAuthority(p)));
        return list;
    }
}
