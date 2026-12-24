package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Các job nền của Flow 04. Tách khỏi CareTaskService để mỗi lần gọi đều đi qua transaction. */
@Slf4j
@Component
@Profile("!shared-db")
@RequiredArgsConstructor
public class CareTaskJobs {

    private static final String ZONE = "Asia/Ho_Chi_Minh";

    private final CareTaskService careTaskService;

    /** 00:05 mỗi ngày: sinh việc chăm sóc (BR-26). */
    @Scheduled(cron = "0 5 0 * * *", zone = ZONE)
    public void generateDaily() {
        careTaskService.generateFor(LocalDate.now());
    }

    /** Mỗi 15 phút: nhắc việc quá hạn. */
    @Scheduled(cron = "0 */15 * * * *", zone = ZONE)
    public void remindOverdue() {
        careTaskService.remindOverdue(LocalDateTime.now());
    }

    /** 23:59: việc chưa làm trong ngày thành Bỏ lỡ. */
    @Scheduled(cron = "0 59 23 * * *", zone = ZONE)
    public void markMissed() {
        careTaskService.markMissed(LocalDate.now());
    }

    /** Khi khởi động: chạy bù nếu server tắt đúng lúc job chạy (việc ngày cũ còn treo, việc hôm nay chưa sinh). */
    @EventListener(ApplicationReadyEvent.class)
    public void catchUp() {
        try {
            LocalDate today = LocalDate.now();
            careTaskService.markMissed(today.minusDays(1));
            if (!careTaskService.hasTasks(today)) careTaskService.generateFor(today);
        } catch (RuntimeException e) {
            log.warn("Care task catch-up failed: {}", e.getMessage());
        }
    }
}
