package com.rtms.config.security;

import com.rtms.config.AppProperties;
import com.rtms.entity.User;
import com.rtms.entity.enums.RoleCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class JwtService {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_PERMISSIONS = "perms";
    private static final String CLAIM_MUST_CHANGE_PASSWORD = "pwc";
    /** Thời điểm phát hành tính bằng mili giây (iat chuẩn chỉ tới giây), dùng để thu hồi token theo tài khoản. */
    private static final String CLAIM_ISSUED_AT_MS = "iatms";

    private final SecretKey key;
    private final long expirationMinutes;

    public JwtService(AppProperties props) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(props.jwt().secret()));
        this.expirationMinutes = props.jwt().expirationMinutes();
    }

    public record IssuedToken(String value, Instant expiresAt) {}

    public IssuedToken issue(User user) {
        Instant now = Instant.now();
        Instant exp = now.plus(expirationMinutes, ChronoUnit.MINUTES);
        Set<String> perms = user.getRole().getPermissions().stream()
                .map(p -> p.getCode())
                .collect(Collectors.toCollection(java.util.TreeSet::new));
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_ROLE, user.getRole().getCode().name())
                .claim(CLAIM_PERMISSIONS, perms)
                .claim(CLAIM_MUST_CHANGE_PASSWORD, user.isMustChangePassword())
                .claim(CLAIM_ISSUED_AT_MS, now.toEpochMilli())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key)
                .compact();
        return new IssuedToken(token, exp);
    }

    /** A valid token's principal plus when it was issued. */
    public record ParsedToken(AuthUser user, Instant issuedAt) {}

    /** Returns the principal if the token is valid and not expired; empty otherwise. */
    public Optional<AuthUser> parse(String token) {
        return parseWithIssuedAt(token).map(ParsedToken::user);
    }

    public Optional<ParsedToken> parseWithIssuedAt(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            List<?> rawPerms = c.get(CLAIM_PERMISSIONS, List.class);
            Set<String> perms = new HashSet<>();
            if (rawPerms != null) rawPerms.forEach(p -> perms.add(String.valueOf(p)));
            Number iatMs = c.get(CLAIM_ISSUED_AT_MS, Number.class);
            Instant issuedAt = iatMs != null ? Instant.ofEpochMilli(iatMs.longValue())
                    : c.getIssuedAt() != null ? c.getIssuedAt().toInstant() : Instant.EPOCH;
            return Optional.of(new ParsedToken(new AuthUser(
                    Long.valueOf(c.getSubject()),
                    c.get(CLAIM_EMAIL, String.class),
                    RoleCode.valueOf(c.get(CLAIM_ROLE, String.class)),
                    perms,
                    Boolean.TRUE.equals(c.get(CLAIM_MUST_CHANGE_PASSWORD, Boolean.class)),
                    c.getId(),
                    c.getExpiration().toInstant()), issuedAt));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
