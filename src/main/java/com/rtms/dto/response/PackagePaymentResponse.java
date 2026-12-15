package com.rtms.dto.response;

import com.rtms.entity.PackagePayment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Lệnh thanh toán QR PayOS: mở checkoutUrl hoặc vẽ qrCode cho chủ ngựa quét. */
public record PackagePaymentResponse(Long orderCode, Long costEntryId, BigDecimal amount, String status,
                                     String checkoutUrl, String qrCode, LocalDateTime expiresAt, LocalDateTime paidAt) {

    public static PackagePaymentResponse from(PackagePayment p) {
        return new PackagePaymentResponse(p.getOrderCode(), p.getCostEntry().getId(), p.getAmount(), p.getStatus().name(),
                p.getCheckoutUrl(), p.getQrCode(), p.getExpiresAt(), p.getPaidAt());
    }
}
