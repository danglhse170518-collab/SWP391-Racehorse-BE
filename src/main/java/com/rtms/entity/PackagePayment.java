package com.rtms.entity;

import com.rtms.entity.enums.PackagePaymentStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Lệnh thanh toán QR PayOS cho một khoản phí gói tháng (cost_entries nguồn PACKAGE_FEE). */
@Entity
@Table(name = "package_payments", indexes = @Index(name = "ix_package_payments_cost_entry", columnList = "cost_entry_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PackagePayment {

    /** Mã đơn gửi PayOS (orderCode), duy nhất. */
    @Id
    @Column(name = "order_code")
    private Long orderCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cost_entry_id", nullable = false)
    private CostEntry costEntry;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "horse_id", nullable = false)
    private Horse horse;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, precision = 14, scale = 0)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PackagePaymentStatus status;

    @Column(name = "checkout_url", length = 500)
    private String checkoutUrl;

    @Column(name = "qr_code", length = 1000)
    private String qrCode;

    @Column(name = "payment_link_id", length = 100)
    private String paymentLinkId;

    /** Mã giao dịch ngân hàng PayOS trả về khi đã nhận tiền. */
    @Column(length = 100)
    private String reference;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;
}
