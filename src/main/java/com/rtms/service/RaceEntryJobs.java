package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Job nền của Flow 05. */
@Slf4j
@Component
@Profile("!shared-db")
@RequiredArgsConstructor
public class RaceEntryJobs {

    private final RaceEntryService raceEntryService;

    /** Mỗi 15 phút: huỷ lượt chờ chủ ngựa quá hạn (BR-29). */
    @Scheduled(cron = "0 */15 * * * *", zone = "Asia/Ho_Chi_Minh")
    public void expireWaiting() {
        raceEntryService.expireWaiting(LocalDateTime.now());
    }

    /** Khi khởi động: chạy bù nếu server đã tắt lúc job lẽ ra chạy. */
    @EventListener(ApplicationReadyEvent.class)
    public void catchUp() {
        try {
            raceEntryService.expireWaiting(LocalDateTime.now());
        } catch (RuntimeException e) {
            log.warn("Race entry catch-up failed: {}", e.getMessage());
        }
    }
}
