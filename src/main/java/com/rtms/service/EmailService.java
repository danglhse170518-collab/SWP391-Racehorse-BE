package com.rtms.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Gửi email. Người làm: BE1.
 * Bản khung chỉ ghi ra log để các bạn khác chạy thử được (đọc mã xác minh trong log).
 * TODO BE1: khi có spring.mail.host thì gửi thật bằng JavaMailSender (ObjectProvider để không bắt buộc),
 * địa chỉ gửi lấy từ app.mail.from.
 */
@Slf4j
@Service
public class EmailService {

    public void send(String to, String subject, String body) {
        log.info("[EMAIL] to={} subject={}\n{}", to, subject, body);
    }
}
