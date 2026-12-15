package com.rtms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Security security, Cors cors, Seed seed, Verification verification, Upload upload, Mail mail) {

    public record Jwt(String secret, long expirationMinutes) {}

    public record Security(int maxFailedAttempts, int lockMinutes) {}

    public record Cors(List<String> allowedOrigins) {}

    /** demoData = true: tạo tài khoản bác sĩ thú y, HLV, người chăm ngựa và khu/ô chuồng mẫu để chạy thử. */
    public record Seed(String adminEmail, String adminPassword, String adminFullName, String adminPhone,
                       boolean demoData) {}

    public record Verification(int codeValidHours, int resendCooldownSeconds, int maxSendsPerDay,
                               int maxWrongAttempts, int unverifiedRetentionDays) {}

    /** Thư mục lưu file upload và dung lượng tối đa mỗi file giấy tờ (BR-53: 10 MB). */
    public record Upload(String dir, long maxDocumentBytes, long maxVideoBytes) {}

    /** Gửi email thật khi spring.mail.host được cấu hình; nếu không chỉ ghi mã vào log. */
    public record Mail(String from) {}
}
