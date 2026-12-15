package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneId;

/** 05:45 ngày 1 hằng tháng ghi phí gói của tháng trước (trước khi lập hoá đơn lúc 06:00). */
@Component
@RequiredArgsConstructor
public class PackageJobs {

    private static final String ZONE = "Asia/Ho_Chi_Minh";
    private final PackageService service;

    @Scheduled(cron = "0 45 5 1 * *", zone = ZONE)
    public void chargePreviousMonth() {
        service.charge(YearMonth.now(ZoneId.of(ZONE)).minusMonths(1));
    }
}
