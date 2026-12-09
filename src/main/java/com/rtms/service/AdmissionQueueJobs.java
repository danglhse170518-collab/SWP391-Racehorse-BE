package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Mỗi sáng báo quản lý khi hàng chờ ô chuồng có thể được xử lý. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdmissionQueueJobs {

    private final AdmissionService admissionService;

    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        if (admissionService.notifyManagerOfAvailableStall()) {
            log.info("Admission queue: manager notified of available stall");
        }
    }
}
