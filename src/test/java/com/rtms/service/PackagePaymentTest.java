package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.Invoice;
import com.rtms.entity.InvoiceLine;
import com.rtms.entity.PackagePayment;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.PackagePaymentStatus;
import com.rtms.entity.enums.RoleCode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Chủ ngựa trả phí gói bằng QR PayOS: tạo lệnh, webhook có chữ ký, kiểm tra lại với PayOS. */
class PackagePaymentTest extends TrainingTestBase {

    @Autowired PackagePaymentService service;
    @Autowired CostEntryService costEntryService;
    @Autowired ObjectMapper json;
    @Autowired com.rtms.repository.CostEntryRepository costs;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean PayOsClient payOs;

    private void checkLedger(long orderCode, String status, long amount, long paid) {
        em.flush();
        var row = jdbc.queryForMap("""
                select o.status as order_status, o.amount, o.checkout_url, o.payment_id, i.status as invoice_status,
                       i.total_amount, i.paid_amount, i.owner_id, l.amount as line_amount, l.horse_id, l.line_type,
                       p.method, p.amount as receipt_amount, p.paid_at, p.reference
                from payment_orders o join invoices i on o.invoice_id=i.id
                join invoice_lines l on l.invoice_id=i.id
                join cost_entries c on c.invoice_line_id=l.id
                join package_payments pp on pp.cost_entry_id=c.id and pp.order_code=o.order_code
                left join payments p on p.id=o.payment_id and p.invoice_id=i.id
                where o.order_code=?
                """, orderCode);
        assertThat(row.get("order_status")).isEqualTo(status);
        assertThat(row.get("checkout_url")).isNotNull();
        assertThat(row.get("owner_id")).isEqualTo(owner.getId());
        assertThat(row.get("horse_id")).isEqualTo(horse.getId());
        assertThat(row.get("line_type")).isEqualTo("TRAINING");
        assertThat(row.get("amount")).isEqualTo(BigDecimal.valueOf(amount));
        assertThat(row.get("line_amount")).isEqualTo(BigDecimal.valueOf(amount));
        assertThat(row.get("total_amount")).isEqualTo(BigDecimal.valueOf(amount));
        assertThat(row.get("paid_amount")).isEqualTo(BigDecimal.valueOf(paid));
        assertThat(row.get("invoice_status")).isEqualTo(paid == 0 ? "ISSUED" : "PAID");
        if (paid == 0) {
            assertThat(row.get("payment_id")).isNull();
        } else {
            assertThat(row.get("method")).isEqualTo("PAYOS");
            assertThat(row.get("reference")).isNotNull();
            assertThat(row.get("paid_at")).isNotNull();
            assertThat(row.get("receipt_amount")).isEqualTo(BigDecimal.valueOf(paid));
        }
        assertThat(jdbc.queryForObject("""
                select count(*) from payments where invoice_id=(select invoice_id from payment_orders where order_code=?)
                """, Integer.class, orderCode)).isEqualTo(paid == 0 ? 0 : 1);
    }

    private Long fee(String amount, YearMonth month) {
        costEntryService.record(horse, CostCategory.TRAINING, new BigDecimal(amount), PackageService.SOURCE,
                horse.getId(), "Gói cơ bản tháng " + month, month.atEndOfMonth());
        return costs.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId()).stream()
                .filter(c -> c.getCostDate().equals(month.atEndOfMonth())).findFirst().orElseThrow().getId();
    }

    @Test
    void ownerPaysPackageFeeByQrAndWebhookMarksItPaid() throws Exception {
        Long feeId = fee("6000000", YearMonth.now().minusMonths(1));
        when(payOs.createLink(anyLong(), eq(6000000L), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://pay.payos.vn/web/abc", "000201QR", "plid"));

        horse.setPackageDueDate(java.time.LocalDate.now().plusDays(3));
        assertThat(com.rtms.dto.response.HorseResponse.from(horse).initialPackagePaid()).isFalse();
        var order = service.pay(feeId, auth(owner));
        assertThat(order.status()).isEqualTo("PENDING");
        assertThat(order.checkoutUrl()).isEqualTo("https://pay.payos.vn/web/abc");
        assertThat(service.pay(feeId, auth(owner)).orderCode()).isEqualTo(order.orderCode());
        checkLedger(order.orderCode(), "PENDING", 6000000, 0);
        verify(payOs, times(1)).createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong());
        assertThat(service.myFees(auth(owner))).singleElement()
                .satisfies(f -> assertThat(f.pendingOrderCode()).isEqualTo(order.orderCode()));

        var stranger = user("other.owner@rtms.test", RoleCode.HORSE_OWNER);
        assertThatThrownBy(() -> service.pay(feeId, auth(stranger)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));

        var bad = json.readTree("{\"code\":\"00\",\"data\":{\"orderCode\":" + order.orderCode()
                + ",\"amount\":6000000,\"code\":\"00\",\"reference\":\"FT1\"},\"signature\":\"bad\"}");
        assertThatThrownBy(() -> service.webhook(bad))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        var body = json.readTree("{\"code\":\"00\",\"data\":{\"orderCode\":" + order.orderCode()
                + ",\"amount\":6000000,\"code\":\"00\",\"reference\":\"FT1\"},\"signature\":\"ok\"}");
        when(payOs.verifyWebhook(any(), eq("ok"))).thenReturn(true);
        service.webhook(body);
        service.webhook(body);
        checkLedger(order.orderCode(), "PAID", 6000000, 6000000);
        assertThat(com.rtms.dto.response.HorseResponse.from(horse).initialPackagePaid()).isTrue();

        assertThat(service.myFees(auth(owner))).singleElement().satisfies(f -> {
            assertThat(f.paid()).isTrue();
            assertThat(f.reference()).isEqualTo("FT1");
        });
        assertThat(titlesOf(owner)).containsOnlyOnce("Đã nhận thanh toán phí gói");
        assertThat(titlesOf(manager)).contains("Chủ ngựa đã thanh toán phí gói");
        assertThat(service.feesOfMonth(YearMonth.now().minusMonths(1))).anyMatch(f -> f.paid() && f.costEntryId().equals(feeId));
        assertThatThrownBy(() -> service.pay(feeId, auth(owner)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));

        when(payOs.verifyWebhook(any(), eq("ok"))).thenReturn(true);
        service.webhook(json.readTree("{\"code\":\"00\",\"data\":{\"orderCode\":123,\"amount\":3000,\"code\":\"00\"},\"signature\":\"ok\"}"));
    }

    @Test
    void syncAsksPayOsWhenWebhookHasNotArrived() {
        Long feeId = fee("4000000", YearMonth.now().minusMonths(2));
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://pay.payos.vn/web/x", "QR", "id"));
        var order = service.pay(feeId, auth(owner));

        when(payOs.getStatus(order.orderCode())).thenReturn(new PayOsClient.Status("PENDING", 0, null));
        assertThat(service.sync(order.orderCode(), auth(owner)).status()).isEqualTo("PENDING");
        when(payOs.getStatus(order.orderCode())).thenReturn(new PayOsClient.Status("PAID", 4000000, "FT9"));
        assertThat(service.sync(order.orderCode(), auth(owner)).status()).isEqualTo("PAID");
        assertThat(service.sync(order.orderCode(), auth(manager)).status()).isEqualTo("PAID");
        checkLedger(order.orderCode(), "PAID", 4000000, 4000000);
    }

    @Test
    void cancelledAndExpiredOrdersAreNotReceiptsAndRetryUsesSameInvoice() {
        var feeId = fee("12000", YearMonth.now());
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://example.org/checkout", "QR", "id"));
        Long lineId = null;
        for (String state : new String[]{"CANCELLED", "EXPIRED"}) {
            var order = service.pay(feeId, auth(owner));
            when(payOs.getStatus(order.orderCode())).thenReturn(new PayOsClient.Status(state, 0, null));
            service.sync(order.orderCode(), auth(owner));
            checkLedger(order.orderCode(), state, 12000, 0);
            var current = costs.findById(feeId).orElseThrow().getInvoiceLineId();
            if (lineId == null) lineId = current;
            assertThat(current).isEqualTo(lineId);
        }
        var replacement = service.pay(feeId, auth(owner));
        checkLedger(replacement.orderCode(), "PENDING", 12000, 0);
        assertThat(costs.findById(feeId).orElseThrow().getInvoiceLineId()).isEqualTo(lineId);
    }

    @Test
    void delayedWebhookForLegacyQrClosesTheReplacementAndCanOnlyCreditOnce() throws Exception {
        var feeId = fee("12000", YearMonth.now());
        var legacy = PackagePayment.builder().orderCode(777L).owner(owner).horse(horse)
                .amount(BigDecimal.valueOf(12000)).costEntry(costs.findById(feeId).orElseThrow())
                .status(PackagePaymentStatus.PENDING).createdAt(LocalDateTime.now().minusMinutes(29))
                .expiresAt(LocalDateTime.now().plusMinutes(1)).checkoutUrl("https://example.org/old").build();
        em.persist(legacy);
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://example.org/new", "QR", "new"));
        var replacement = service.pay(feeId, auth(owner));
        checkLedger(777L, "EXPIRED", 12000, 0);
        when(payOs.verifyWebhook(any(), eq("ok"))).thenReturn(true);
        for (long code : new long[]{777L, replacement.orderCode()}) {
            service.webhook(json.readTree("""
                    {"data":{"orderCode":%d,"amount":12000,"code":"00","reference":"TX%d"},"signature":"ok"}
                    """.formatted(code, code)));
        }
        checkLedger(777L, "PAID", 12000, 12000);
        assertThat(jdbc.queryForObject("select status from payment_orders where order_code=? and payment_id is null",
                String.class, replacement.orderCode())).isEqualTo("EXPIRED");
    }

    @Test
    void failedOrMismatchedCallbacksCannotSettleAnOrder() throws Exception {
        var feeId = fee("12000", YearMonth.now());
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://example.org/checkout", "QR", "id"));
        var code = service.pay(feeId, auth(owner)).orderCode();
        when(payOs.verifyWebhook(any(), eq("ok"))).thenReturn(true);
        for (String fields : new String[]{"\"amount\":12000,\"code\":\"01\"", "\"amount\":1000,\"code\":\"00\"",
                "\"amount\":15000,\"code\":\"00\"", "\"amount\":12000"}) {
            service.webhook(json.readTree("""
                    {"code":"00","data":{"orderCode":%d,%s},"signature":"ok"}
                    """.formatted(code, fields)));
        }
        when(payOs.getStatus(code)).thenReturn(new PayOsClient.Status("PAID", 11000, "FT"));
        assertThat(service.sync(code, auth(owner)).status()).isEqualTo("PENDING");
        checkLedger(code, "PENDING", 12000, 0);
    }

    @Test
    void linkedInvoiceWithOtherItemsOnlyCreditsThePackageShare() {
        var month = YearMonth.now();
        var feeId = fee("12000", month);
        var invoice = Invoice.builder().invoiceNo("INV-123").ownerId(owner.getId()).periodMonth(month.toString())
                .totalAmount(BigDecimal.valueOf(20000)).paidAmount(BigDecimal.ZERO)
                .status(Invoice.Status.ISSUED).dueDate(month.atEndOfMonth()).build();
        em.persist(invoice);
        var line = InvoiceLine.builder().invoice(invoice).horseId(horse.getId())
                .lineType("TRAINING").amount(BigDecimal.valueOf(12000)).build();
        em.persist(line);
        em.persist(InvoiceLine.builder().invoice(invoice).horseId(horse.getId())
                .lineType("ENTRY").amount(BigDecimal.valueOf(8000)).build());
        costs.findById(feeId).orElseThrow().setInvoiceLineId(line.getId());
        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenReturn(new PayOsClient.Link("https://example.org/checkout", "QR", "id"));
        var code = service.pay(feeId, auth(owner)).orderCode();
        em.flush();
        em.clear();
        when(payOs.getStatus(code)).thenReturn(new PayOsClient.Status("PAID", 12000, "FT"));
        service.sync(code, auth(manager));
        em.flush();
        em.clear();
        var updated = em.find(Invoice.class, invoice.getId());
        assertThat(updated.getPaidAmount()).isEqualByComparingTo("12000");
        assertThat(updated.getTotalAmount()).isEqualByComparingTo("20000");
        assertThat(updated.getStatus()).isEqualTo(Invoice.Status.PARTLY_PAID);
    }

    @Test
    void webhookSignatureFollowsPayOsFormat() throws Exception {
        var data = new ObjectMapper().readTree("{\"orderCode\":123,\"amount\":3000,\"description\":\"VQRIO123\","
                + "\"reference\":\"TF230204212323\",\"code\":\"00\",\"counterAccountName\":null}");
        assertThat(PayOsClient.dataString(data))
                .isEqualTo("amount=3000&code=00&counterAccountName=&description=VQRIO123&orderCode=123&reference=TF230204212323");
        var client = new PayOsClient("cid", "key", "secret", "http://localhost", new ObjectMapper());
        String sig = PayOsClient.hmac("secret", PayOsClient.dataString(data));
        assertThat(client.verifyWebhook(data, sig)).isTrue();
        assertThat(client.verifyWebhook(data, PayOsClient.hmac("other", PayOsClient.dataString(data)))).isFalse();
        assertThat(new PayOsClient("", "", "", "http://localhost", new ObjectMapper()).verifyWebhook(data, sig)).isFalse();
    }
}
