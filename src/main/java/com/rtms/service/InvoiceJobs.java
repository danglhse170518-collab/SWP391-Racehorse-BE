package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/** BR-47: 06:00 ngày 1 tạo hoá đơn nháp của tháng trước; BR-50: 08:00 hằng ngày kiểm tra quá hạn và nhắc. */
@Component
@RequiredArgsConstructor
public class InvoiceJobs {

    private static final String ZONE = "Asia/Ho_Chi_Minh";
    private final InvoiceService service;

    @Scheduled(cron = "0 0 6 1 * *", zone = ZONE)
    public void generatePreviousMonth() {
        service.generate(YearMonth.now(ZoneId.of(ZONE)).minusMonths(1));
    }

    @Scheduled(cron = "0 0 8 * * *", zone = ZONE)
    public void checkOverdue() {
        service.checkOverdue(LocalDate.now(ZoneId.of(ZONE)));
    }
}
