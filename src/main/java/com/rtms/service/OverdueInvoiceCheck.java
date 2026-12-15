package com.rtms.service;

import com.rtms.entity.enums.InvoiceStatus;
import com.rtms.repository.InvoiceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** BR-50: chủ ngựa có hoá đơn quá hạn hơn overdueDays ngày thì không đăng ký đua mới; trả đủ là gỡ chặn ngay. */
@Component
@RequiredArgsConstructor
public class OverdueInvoiceCheck {

    private final InvoiceRepository invoiceRepository;

    public boolean blocksNewRaceEntries(Long ownerId, int overdueDays) {
        return invoiceRepository.existsByOwner_IdAndStatusAndDueDateBefore(ownerId, InvoiceStatus.OVERDUE,
                LocalDate.now().minusDays(overdueDays));
    }
}
