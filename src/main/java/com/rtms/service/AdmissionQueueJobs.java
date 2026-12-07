package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** BR-56: mỗi sáng báo Club Manager khi có ô trống cho hàng chờ, hỏi lại chủ ngựa sau 60 ngày, tự huỷ nếu không trả lời. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdmissionQueueJobs {

    private final AdmissionService admissionService;

    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        var r = admissionService.runQueueChecks(LocalDateTime.now());
        if (r.asked() + r.cancelled() > 0 || r.managerAlerted()) {
            log.info("Admission queue: asked {}, cancelled {}, manager alerted {}", r.asked(), r.cancelled(), r.managerAlerted());
        }
    }
}
