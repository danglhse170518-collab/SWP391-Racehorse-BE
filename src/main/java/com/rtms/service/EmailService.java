package com.rtms.service;

import com.rtms.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gửi email, theo thứ tự ưu tiên:
 * 1. Mailjet HTTP API khi có MAILJET_API_KEY và MAILJET_SECRET_KEY;
 * 2. Brevo HTTP API khi có BREVO_API_KEY (cả hai qua cổng 443, chạy được trên Render Free vốn chặn cổng SMTP);
 * 3. SMTP khi có MAIL_HOST (timeout 10 giây, xem application.yml);
 * 4. không cấu hình gì thì chỉ ghi nội dung vào log để chạy thử ở máy cá nhân.
 * Email được gửi sau khi transaction commit, trên luồng riêng, nên request không phải chờ và lỗi gửi mail
 * không làm hỏng nghiệp vụ (người dùng bấm "Gửi lại mã").
 */
@Slf4j
@Service
public class EmailService {

    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";
    private static final String MAILJET_URL = "https://api.mailjet.com/v3.1/send";

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties props;
    private final String mailHost;
    private final String brevoApiKey;
    private final String mailjetApiKey;
    private final String mailjetSecretKey;
    private final String fromName;
    private final RestClient http;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "email-sender");
        t.setDaemon(true);
        return t;
    });

    public EmailService(ObjectProvider<JavaMailSender> mailSender, AppProperties props,
                        @Value("${spring.mail.host:}") String mailHost,
                        @Value("${BREVO_API_KEY:}") String brevoApiKey,
                        @Value("${MAILJET_API_KEY:}") String mailjetApiKey,
                        @Value("${MAILJET_SECRET_KEY:}") String mailjetSecretKey,
                        @Value("${MAIL_FROM_NAME:RTMS}") String fromName) {
        this.mailSender = mailSender;
        this.props = props;
        this.mailHost = mailHost;
        this.brevoApiKey = brevoApiKey.trim();
        this.mailjetApiKey = mailjetApiKey.trim();
        this.mailjetSecretKey = mailjetSecretKey.trim();
        this.fromName = fromName;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(10_000);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public void send(String to, String subject, String body) {
        Runnable task = () -> deliver(to, subject, body);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.execute(task);
                }
            });
        } else {
            executor.execute(task);
        }
    }

    void deliver(String to, String subject, String body) {
        try {
            if (!mailjetApiKey.isBlank() && !mailjetSecretKey.isBlank()) {
                http.post().uri(MAILJET_URL)
                        .headers(h -> h.setBasicAuth(mailjetApiKey, mailjetSecretKey))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(Map.of("Messages", List.of(Map.of(
                                "From", Map.of("Email", props.mail().from(), "Name", fromName),
                                "To", List.of(Map.of("Email", to)),
                                "Subject", subject,
                                "TextPart", body))))
                        .retrieve().toBodilessEntity();
                log.info("Đã gửi email qua Mailjet tới {} | {}", to, subject);
            } else if (!brevoApiKey.isBlank()) {
                http.post().uri(BREVO_URL)
                        .header("api-key", brevoApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(Map.of("sender", Map.of("name", fromName, "email", props.mail().from()),
                                "to", List.of(Map.of("email", to)),
                                "subject", subject,
                                "textContent", body))
                        .retrieve().toBodilessEntity();
                log.info("Đã gửi email qua Brevo tới {} | {}", to, subject);
            } else if (!mailHost.isBlank() && mailSender.getIfAvailable() != null) {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(props.mail().from());
                msg.setTo(to);
                msg.setSubject(subject);
                msg.setText(body);
                mailSender.getObject().send(msg);
                log.info("Đã gửi email qua SMTP tới {} | {}", to, subject);
            } else {
                log.info("[EMAIL - chưa cấu hình gửi mail] To: {} | {}\n{}", to, subject, body);
            }
        } catch (Exception e) {
            log.error("Gửi email tới {} thất bại: {}", to, e.getMessage());
        }
    }
}
