package com.rtms.dto.response;

import com.rtms.entity.Invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Hoá đơn tháng kèm các dòng (theo ngựa) và các lần trả tiền. */
public record InvoiceResponse(Long id, String invoiceNo, Long ownerId, String ownerName, String periodMonth,
                              String status, String statusLabel, BigDecimal totalAmount, BigDecimal paidAmount,
                              BigDecimal remaining, LocalDateTime issuedAt, LocalDate dueDate,
                              List<Line> lines, List<PaymentInfo> payments) {

    public record Line(Long id, String lineType, Long horseId, String horseName, String description, BigDecimal amount,
                       String adjustmentReason) {}

    public record PaymentInfo(Long id, BigDecimal amount, String method, String reference, LocalDateTime paidAt) {}

    public static InvoiceResponse from(Invoice i, boolean detail) {
        return new InvoiceResponse(i.getId(), i.getInvoiceNo(), i.getOwner().getId(), i.getOwner().getFullName(),
                i.getPeriodMonth(), i.getStatus().name(), i.getStatus().label(), i.getTotalAmount(), i.getPaidAmount(),
                i.remaining(), i.getIssuedAt(), i.getDueDate(),
                !detail ? null : i.getLines().stream().map(l -> new Line(l.getId(), l.getLineType().name(),
                        l.getHorse() == null ? null : l.getHorse().getId(), l.getHorse() == null ? null : l.getHorse().getName(),
                        l.getDescription(), l.getAmount(), l.getAdjustmentReason())).toList(),
                !detail ? null : i.getPayments().stream().map(p -> new PaymentInfo(p.getId(), p.getAmount(),
                        p.getMethod().name(), p.getReference(), p.getPaidAt())).toList());
    }
}
