package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Các job nền của Flow 02. Tách khỏi service để mỗi lần gọi đều đi qua transaction của service. */
@Slf4j
@Component
@Profile("!shared-db")
@RequiredArgsConstructor
public class TrainingJobs {

    private static final String ZONE = "Asia/Ho_Chi_Minh";

    private final TrainingSessionService sessionService;
    private final TrainingCoverageService coverageService;
    private final VitalSignService vitalSignService;
    private final java.time.Clock clock;

    /** 07:00 mỗi ngày: độ phủ giáo án và nhắc gia hạn (BR-60), quét huỷ buổi Vừa/Nặng của ngựa bị khoá (BR-14). */
    @Scheduled(cron = "0 0 7 * * *", zone = ZONE)
    public void checkCoverage() {
        var result = coverageService.check(LocalDate.now(clock));
        int canceled = sessionService.cancelDemandingSessionsOfLockedHorses();
        log.info("Training coverage: {} horses without plan, {} plans ending soon, {} sessions canceled by locks",
                result.horsesWithoutPlan(), result.plansEndingSoon(), canceled);
    }

    /** 23:59 mỗi ngày: buổi chưa tập trong ngày thành Bỏ lỡ, nhắc lên lịch lại khi bỏ lỡ liên tiếp (BR-60). */
    @Scheduled(cron = "0 59 23 * * *", zone = ZONE)
    public void markMissed() {
        int n = sessionService.markMissed(LocalDate.now(clock));
        if (n > 0) log.info("Marked {} training sessions as missed", n);
    }

    /** Mỗi giờ: nhắc bác sĩ các buổi Vừa/Nặng sắp hết hạn nhập chỉ số (BR-16). */
    @Scheduled(cron = "0 0 * * * *", zone = ZONE)
    public void remindVitals() {
        int n = vitalSignService.remindExpiringVitals(java.time.LocalDateTime.now(clock));
        if (n > 0) log.info("Reminded vets about {} sessions awaiting vital signs", n);
    }

    /** Khi khởi động: chạy bù nếu server tắt đúng lúc job chạy (buổi các ngày cũ còn treo ở Đã lên lịch). */
    @EventListener(ApplicationReadyEvent.class)
    public void catchUp() {
        try {
            sessionService.markMissed(LocalDate.now(clock).minusDays(1));
        } catch (RuntimeException e) {
            log.warn("Training catch-up failed: {}", e.getMessage());
        }
    }
}
