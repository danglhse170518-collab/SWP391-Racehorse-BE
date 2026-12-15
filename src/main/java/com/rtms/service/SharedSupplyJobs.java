package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneId;

/** BR-42: 05:30 ngày 1 hằng tháng chia chi phí vật tư dùng chung của tháng trước (trước khi lập hoá đơn lúc 06:00). */
@Component
@RequiredArgsConstructor
public class SharedSupplyJobs {

    private static final String ZONE = "Asia/Ho_Chi_Minh";

    private final SharedSupplyService service;

    @Scheduled(cron = "0 30 5 1 * *", zone = ZONE)
    public void allocatePreviousMonth() {
        service.allocate(YearMonth.now(ZoneId.of(ZONE)).minusMonths(1));
    }
}
