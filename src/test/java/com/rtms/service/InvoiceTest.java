package com.rtms.service;

import com.rtms.entity.Invoice;
import com.rtms.entity.enums.*;
import com.rtms.repository.CostEntryRepository;
import com.rtms.repository.InvoiceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Flow 06: hoá đơn tháng trọn gói, phát hành, ghi nhận tiền, quá hạn và chặn đăng ký đua (BR-47..BR-50). */
class InvoiceTest extends TrainingTestBase {

    @Autowired InvoiceService invoices;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CostEntryService costEntryService;
    @Autowired CostEntryRepository costs;
    @Autowired OverdueInvoiceCheck overdueCheck;

    private Invoice ownerInvoice(String period) {
        return invoiceRepository.findByOwner_IdAndStatusNotOrderByIdDesc(owner.getId(), InvoiceStatus.PAID).stream()
                .filter(i -> i.getPeriodMonth().equals(period)).findFirst().orElseThrow();
    }

    @Test
    void monthlyInvoiceBillsOnlyPackageAndEntryFeesThenIsIssuedAndPaid() {
        YearMonth month = YearMonth.now();
        LocalDate end = month.atEndOfMonth();
        costEntryService.record(horse, CostCategory.TRAINING, new BigDecimal("5000000"), PackageService.SOURCE, horse.getId(), "Gói cơ bản", end);
        costEntryService.record(horse, CostCategory.ENTRY, new BigDecimal("500000"), "RACE_ENTRY", 1L, "Phí đăng ký đua", end);
        costEntryService.record(horse, CostCategory.FEED, new BigDecimal("100000"), "CARE_TASK", 1L, "Thức ăn", end);

        invoices.generate(month);
        Invoice inv = ownerInvoice(month.toString());
        assertThat(inv.getStatus()).isEqualTo(InvoiceStatus.DRAFT);
        assertThat(inv.getTotalAmount()).isEqualByComparingTo("5500000");
        assertThat(inv.getLines()).hasSize(2).noneMatch(l -> l.getLineType() == InvoiceLineType.FEED);
        assertThat(costs.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId()))
                .allSatisfy(c -> assertThat(c.getInvoiceLineId()).isNotNull());
        invoices.generate(month);
        assertThat(invoiceRepository.findByOwner_IdAndStatusNotOrderByIdDesc(owner.getId(), InvoiceStatus.PAID)).hasSize(1);

        invoices.addAdjustment(inv.getId(), new BigDecimal("-500000"), "Giảm cho khách quen", auth(manager));
        var issued = invoices.issue(inv.getId(), auth(manager));
        assertThat(issued.status()).isEqualTo("ISSUED");
        assertThat(issued.totalAmount()).isEqualByComparingTo("5000000");
        assertThat(issued.dueDate()).isEqualTo(LocalDate.now().plusDays(15));
        assertThat(titlesOf(owner)).anyMatch(t -> t.startsWith("Hoá đơn tháng"));
        assertThatThrownBy(() -> invoices.addAdjustment(inv.getId(), BigDecimal.ONE, "x", auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        assertThat(invoices.recordPayment(inv.getId(), new BigDecimal("2000000"), PaymentMethod.CASH, null, auth(manager))
                .status()).isEqualTo("PARTLY_PAID");
        assertThatThrownBy(() -> invoices.recordPayment(inv.getId(), new BigDecimal("3000001"), PaymentMethod.TRANSFER, "CK", auth(manager)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        var paid = invoices.recordPayment(inv.getId(), new BigDecimal("3000000"), PaymentMethod.TRANSFER, "CK123", auth(manager));
        assertThat(paid.status()).isEqualTo("PAID");
        assertThat(paid.payments()).hasSize(2);
        assertThat(invoices.mine(auth(owner))).extracting(r -> r.id()).contains(inv.getId());
    }

    @Test
    void invoiceOverdueMoreThanThirtyDaysBlocksRaceEntriesUntilPaid() {
        Invoice inv = invoiceRepository.save(Invoice.builder().invoiceNo("INV-TEST-" + owner.getId()).owner(owner)
                .periodMonth("2026-01").totalAmount(new BigDecimal("1000000")).status(InvoiceStatus.ISSUED)
                .dueDate(LocalDate.now().minusDays(31)).build());

        var check = invoices.checkOverdue(LocalDate.now());
        assertThat(check.newlyOverdue()).isGreaterThanOrEqualTo(1);
        assertThat(inv.getStatus()).isEqualTo(InvoiceStatus.OVERDUE);
        assertThat(inv.getLastReminderDay()).isEqualTo(7);
        assertThat(titlesOf(owner)).contains("Hoá đơn quá hạn 7 ngày");
        assertThat(overdueCheck.blocksNewRaceEntries(owner.getId(), 30)).isTrue();

        invoices.recordPayment(inv.getId(), new BigDecimal("1000000"), PaymentMethod.CASH, null, auth(manager));
        assertThat(inv.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(overdueCheck.blocksNewRaceEntries(owner.getId(), 30)).isFalse();
    }
}
