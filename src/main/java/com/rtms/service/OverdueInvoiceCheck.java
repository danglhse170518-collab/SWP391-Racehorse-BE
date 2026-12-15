package com.rtms.service;

import org.springframework.stereotype.Component;

/**
 * BR-50: chủ ngựa có hoá đơn quá hạn quá số ngày cho phép thì ngựa của họ không được đăng ký đua mới.
 * Hoá đơn thuộc Flow 06 (chưa làm) nên tạm thời chưa chặn ai. Khi có InvoiceService, thay thân hàm bằng
 * truy vấn hoá đơn OVERDUE có due_date trước (hôm nay - overdueDays) của chủ ngựa.
 */
@Component
public class OverdueInvoiceCheck {

    public boolean blocksNewRaceEntries(Long ownerId, int overdueDays) {
        return false;
    }
}
