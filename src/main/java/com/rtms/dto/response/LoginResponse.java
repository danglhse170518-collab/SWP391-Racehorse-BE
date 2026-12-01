package com.rtms.dto.response;

import java.time.Instant;

/**
 * mustChangePassword = true means the client must open the Change Password screen
 * before anything else (SRS: first log-in with a temporary password).
 */
public record LoginResponse(String accessToken, String tokenType, Instant expiresAt,
                            boolean mustChangePassword, UserInfo user) {}
