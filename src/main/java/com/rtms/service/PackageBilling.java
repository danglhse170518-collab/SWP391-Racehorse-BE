package com.rtms.service;

import com.rtms.entity.CostEntry;
import com.rtms.entity.Invoice;
import com.rtms.entity.InvoiceLine;
import com.rtms.entity.PackagePayment;
import com.rtms.entity.Payment;
import com.rtms.entity.PaymentOrder;
import com.rtms.entity.enums.PackagePaymentStatus;
import com.rtms.exception.ApiException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Objects;

/** Ghi sổ trong cùng giao dịch với phí gói. Mỗi mã PayOS chỉ gắn với một lệnh và một khoản thu. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PackageBilling {
    private final EntityManager em;
    private final PackageSettings settings;

    public boolean hasOrder(long code) {
        return em.find(PaymentOrder.class, code) != null;
    }

    private static String invoiceNo(CostEntry fee) {
        return "PKG-" + Long.toString(fee.getId(), 36);
    }

    private Invoice issue(CostEntry fee, LocalDateTime now) {
        var horse = fee.getHorse();
        var due = horse.getPackageDueDate();
        var invoice = Invoice.builder()
                .invoiceNo(invoiceNo(fee)).ownerId(horse.getOwner().getId())
                .periodMonth(YearMonth.from(fee.getCostDate()).toString())
                .totalAmount(fee.getAmount()).paidAmount(BigDecimal.ZERO).status(Invoice.Status.ISSUED)
                .issuedAt(now).dueDate(due != null ? due : now.toLocalDate().plusDays(settings.invoiceDueDays()))
                .build();
        em.persist(invoice);
        var line = InvoiceLine.builder().invoice(invoice).horseId(horse.getId())
                .lineType(fee.getCategory().name()).description(fee.getDescription()).amount(fee.getAmount()).build();
        em.persist(line);
        fee.setInvoiceLineId(line.getId());
        return invoice;
    }

    private InvoiceLine linkedLine(CostEntry fee) {
        InvoiceLine line = em.find(InvoiceLine.class, fee.getInvoiceLineId());
        if (line == null || !Objects.equals(line.getHorseId(), fee.getHorse().getId())
                || !fee.getCategory().name().equals(line.getLineType())) {
            throw ApiException.conflict("Dòng hóa đơn không khớp với khoản phí gói.");
        }
        return line;
    }

    private Invoice lockInvoice(InvoiceLine line, CostEntry fee) {
        Invoice invoice = em.find(Invoice.class, line.getInvoice().getId(), LockModeType.PESSIMISTIC_WRITE);
        if (invoice == null || fee.getHorse().getOwner() == null
                || !invoice.getOwnerId().equals(fee.getHorse().getOwner().getId())
                || !invoice.getPeriodMonth().equals(YearMonth.from(fee.getCostDate()).toString())) {
            throw ApiException.conflict("Hóa đơn không khớp chủ ngựa hoặc kỳ tính phí.");
        }
        return invoice;
    }

    private Invoice payableInvoice(CostEntry fee, LocalDateTime now) {
        if (fee.getInvoiceLineId() == null) return issue(fee, now);
        var line = linkedLine(fee);
        var invoice = lockInvoice(line, fee);
        if (invoice.getStatus() == Invoice.Status.DRAFT || invoice.getStatus() == Invoice.Status.PAID
                || line.getAmount().compareTo(fee.getAmount()) != 0
                || invoice.getTotalAmount().subtract(invoice.getPaidAmount()).compareTo(fee.getAmount()) < 0) {
            throw ApiException.conflict("Hóa đơn chưa phát hành hoặc số dư không phù hợp với phí gói.");
        }
        return invoice;
    }

    // Cả lệnh mới và QR đang chờ từ phiên bản cũ đều đi qua đây, sau khi khóa khoản phí.
    public PaymentOrder ensureOrder(PackagePayment request) {
        var fee = request.getCostEntry();
        if (request.getAmount().compareTo(fee.getAmount()) != 0 || fee.getHorse().getOwner() == null
                || !request.getOwner().getId().equals(fee.getHorse().getOwner().getId())) {
            throw ApiException.conflict("Lệnh thanh toán không còn khớp với khoản phí gói.");
        }
        var invoice = payableInvoice(fee, request.getCreatedAt());
        var order = em.find(PaymentOrder.class, request.getOrderCode());
        if (order != null) {
            if (!order.getInvoice().getId().equals(invoice.getId()) || order.getAmount().compareTo(request.getAmount()) != 0
                    || order.getPayment() != null || order.getStatus() != request.getStatus()) {
                throw ApiException.conflict("Lệnh PayOS không khớp với hóa đơn, cần đối soát.");
            }
            return order;
        }
        order = PaymentOrder.builder().orderCode(request.getOrderCode()).invoice(invoice)
                .amount(request.getAmount()).checkoutUrl(request.getCheckoutUrl())
                .expiresAt(request.getExpiresAt()).status(request.getStatus()).build();
        em.persist(order);
        return order;
    }

    public void close(PackagePayment request, PackagePaymentStatus status) {
        var order = ensureOrder(request);
        order.setStatus(status);
        request.setStatus(status);
    }

    public void receive(PackagePayment request, String reference, LocalDateTime paidAt) {
        var order = ensureOrder(request);
        var invoice = order.getInvoice();
        var payment = Payment.builder().invoice(invoice).method("PAYOS").amount(order.getAmount())
                .paidAt(paidAt).reference(reference).build();
        em.persist(payment);
        order.setPayment(payment);
        order.setStatus(PackagePaymentStatus.PAID);
        invoice.setPaidAmount(invoice.getPaidAmount().add(payment.getAmount()));
        invoice.setStatus(invoice.getPaidAmount().compareTo(invoice.getTotalAmount()) == 0
                ? Invoice.Status.PAID : Invoice.Status.PARTLY_PAID);
        request.setStatus(PackagePaymentStatus.PAID);
        request.setPaidAt(paidAt);
        request.setReference(reference);
    }

    /** Đổi gói chỉ được sửa hóa đơn riêng tháng đầu khi chưa thu tiền. */
    public void reprice(CostEntry fee, BigDecimal amount, String description) {
        if (fee.getInvoiceLineId() != null) {
            var line = linkedLine(fee);
            var invoice = lockInvoice(line, fee);
            requireUnpaidPackageInvoice(invoice, fee);
            line.setDescription(description);
            line.setAmount(amount);
            invoice.setTotalAmount(amount);
        }
        fee.setDescription(description);
        fee.setAmount(amount);
    }

    /** Khi hủy nhập chuồng, giữ lịch sử lệnh, thu hồi hóa đơn chưa thu và đảo phí về 0. */
    public void withdraw(CostEntry fee) {
        if (fee.getInvoiceLineId() == null) return;
        var invoice = lockInvoice(linkedLine(fee), fee);
        requireUnpaidPackageInvoice(invoice, fee);
        em.persist(InvoiceLine.builder().invoice(invoice).horseId(fee.getHorse().getId())
                .lineType("ADJUSTMENT").description("Hủy phí tháng đầu")
                .adjustmentReason("Quá hạn thanh toán khi nhập chuồng").amount(fee.getAmount().negate()).build());
        invoice.setTotalAmount(BigDecimal.ZERO);
        invoice.setStatus(Invoice.Status.DRAFT);
        invoice.setIssuedAt(null);
    }

    private static void requireUnpaidPackageInvoice(Invoice invoice, CostEntry fee) {
        if (!invoiceNo(fee).equals(invoice.getInvoiceNo()) || invoice.getPaidAmount().signum() != 0
                || invoice.getTotalAmount().compareTo(fee.getAmount()) != 0) {
            throw ApiException.conflict("Không thể thay đổi một hóa đơn đã thu tiền hoặc có khoản phí khác.");
        }
    }
}
