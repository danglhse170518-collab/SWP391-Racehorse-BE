package com.rtms.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Ngựa vừa được nhận đang chờ chủ chọn gói và thanh toán tháng đầu. servicePackage: gói đang chọn (gợi ý từ hồ sơ);
 * feeId, amount, payment: khoản tháng đầu và lệnh QR đang mở nếu chủ đã chọn gói.
 */
public record PackageDueResponse(Long horseId, String horseCode, String horseName, String servicePackage,
                                 String servicePackageLabel, LocalDate admittedAt, LocalDate dueDate, long daysLeft,
                                 Long feeId, BigDecimal amount, PackagePaymentResponse payment) {}
