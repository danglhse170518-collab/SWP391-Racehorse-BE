package com.rtms.config.security;

import com.rtms.entity.User;
import com.rtms.handler.JsonErrorWriter;
import com.rtms.repository.UserRepository;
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
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        Optional<AuthUser> parsed = jwtService.parse(header.substring(7).trim());
        if (parsed.isEmpty() || blacklist.isRevoked(parsed.get().tokenId())) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
            return;
        }

        AuthUser user = parsed.get();
        // Token cũ hết hiệu lực ngay khi Quản lý khoá tài khoản hoặc đổi vai trò.
        User account = userRepository.findById(user.id()).orElse(null);
        if (account == null || !account.isActive() || account.getRole().getCode() != user.role()) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Tài khoản đã bị khoá hoặc thay đổi quyền. Vui lòng đăng nhập lại.");
            return;
        }

        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean mustChangePassword = user.mustChangePassword() || account.isMustChangePassword();
        if (mustChangePassword && !ALLOWED_BEFORE_PASSWORD_CHANGE.contains(path)) {
            errorWriter.write(response, HttpServletResponse.SC_FORBIDDEN,
                    "Bạn cần đổi mật khẩu tạm trước khi sử dụng hệ thống.");
            return;
        }

        var auth = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }
}
