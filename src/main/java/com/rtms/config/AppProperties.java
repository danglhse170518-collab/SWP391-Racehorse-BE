package com.rtms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Security security, Cors cors, Seed seed,
                            Verification verification, Upload upload, Mail mail) {

    public record Jwt(String secret, long expirationMinutes) {}

    public record Security(int maxFailedAttempts, int lockMinutes) {}

    public record Cors(List<String> allowedOrigins) {}

    /** demoData: tạo thêm tài khoản bác sĩ thú y mẫu và khu/ô chuồng mẫu để chạy thử. */
    public record Seed(String adminEmail, String adminPassword, String adminFullName, boolean demoData) {}

    /** BR-52: mã 6 số, hiệu lực 24 giờ, gửi lại sau 60 giây, tối đa 5 lần/ngày, xoá tài khoản chưa xác minh sau 7 ngày. */
    public record Verification(int codeValidHours, int resendCooldownSeconds, int maxSendsPerDay,
                               int maxWrongAttempts, int unverifiedRetentionDays) {}

    /** Thư mục lưu file upload và dung lượng tối đa mỗi file giấy tờ (BR-53: 10 MB). */
    public record Upload(String dir, long maxDocumentBytes) {}

    /** Gửi email thật khi spring.mail.host được cấu hình; nếu không chỉ ghi mã vào log. */
    public record Mail(String from) {}
}
