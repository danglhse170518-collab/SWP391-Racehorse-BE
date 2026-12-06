package com.rtms.config.security;

import com.rtms.handler.JsonErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;

/** Reads the JWT on every request (SRS: Authentication filter). */
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    /** Endpoints still reachable while the account must change its temporary password. */
    private static final Set<String> ALLOWED_BEFORE_PASSWORD_CHANGE = Set.of(
            "/api/auth/me", "/api/auth/logout", "/api/auth/change-password");

    private final JwtService jwtService;
    private final TokenBlacklist blacklist;
    private final JsonErrorWriter errorWriter;
    private final AccountRevocations accountRevocations;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        Optional<JwtService.ParsedToken> parsed = jwtService.parseWithIssuedAt(header.substring(7).trim());
        // Token đã đăng xuất, hoặc cấp trước khi tài khoản bị vô hiệu hoá / đặt lại mật khẩu (kiểm tra trong bộ nhớ).
        if (parsed.isEmpty() || blacklist.isRevoked(parsed.get().user().tokenId())
                || accountRevocations.isRevoked(parsed.get().user().id(), parsed.get().issuedAt())) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
            return;
        }

        AuthUser user = parsed.get().user();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (user.mustChangePassword() && !ALLOWED_BEFORE_PASSWORD_CHANGE.contains(path)) {
            errorWriter.write(response, HttpServletResponse.SC_FORBIDDEN,
                    "Bạn cần đổi mật khẩu tạm trước khi sử dụng hệ thống.");
            return;
        }

        var auth = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }
}
