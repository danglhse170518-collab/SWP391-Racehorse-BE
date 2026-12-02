package com.rtms.service;

import com.rtms.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Gửi email. Khi chưa cấu hình SMTP (MAIL_HOST trống) thì chỉ ghi nội dung vào log để chạy thử ở máy cá nhân.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties props;

    @Value("${spring.mail.host:}")
    private String mailHost;

    public void send(String to, String subject, String body) {
        if (mailHost == null || mailHost.isBlank() || mailSender.getIfAvailable() == null) {
            log.info("[EMAIL - chưa cấu hình SMTP] To: {} | {}\n{}", to, subject, body);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(props.mail().from());
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            mailSender.getObject().send(msg);
        } catch (MailException e) {
            // Không làm hỏng nghiệp vụ vì lỗi gửi mail; người dùng có thể bấm "Gửi lại mã".
            log.error("Gửi email tới {} thất bại", to, e);
        }
    }
}
