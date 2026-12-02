package com.rtms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Security security, Cors cors, Seed seed) {

    public record Jwt(String secret, long expirationMinutes) {}

    public record Security(int maxFailedAttempts, int lockMinutes) {}

    public record Cors(List<String> allowedOrigins) {}

    /** demoData = true: tạo tài khoản bác sĩ thú y, HLV, người chăm ngựa và khu/ô chuồng mẫu để chạy thử. */
    public record Seed(String adminEmail, String adminPassword, String adminFullName, String adminPhone,
                       boolean demoData) {}
}
