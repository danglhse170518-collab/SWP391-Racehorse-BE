package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.enums.CostCategory;
import com.rtms.exception.ApiException;
import com.rtms.repository.CostEntryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.TestTransaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Dùng DB riêng vì các luồng phải nhìn thấy dữ liệu đã commit của nhau. */
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:billing;MODE=MySQL;LOCK_TIMEOUT=10000")
@DirtiesContext
class PackagePaymentConcurrencyTest extends TrainingTestBase {
    @Autowired PackagePaymentService service;
    @Autowired CostEntryService costs;
    @Autowired CostEntryRepository entries;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @MockitoBean PayOsClient payOs;

    @Test
    void failedCheckoutRollsBackThenConcurrentRetriesAndCallbacksPostOnlyOneReceipt() throws Exception {
        var actor = auth(owner);
        costs.record(horse, CostCategory.TRAINING, BigDecimal.valueOf(12000), PackageService.SOURCE,
                horse.getId(), "Gói cơ bản", YearMonth.now().atEndOfMonth());
        var id = entries.findBySourceTypeAndSourceId(PackageService.SOURCE, horse.getId()).getFirst().getId();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        when(payOs.createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong()))
                .thenThrow(ApiException.conflict("PayOS unavailable"))
                .thenReturn(new PayOsClient.Link("https://example.org/checkout", "QR", "link"));
        assertThatThrownBy(() -> service.pay(id, actor)).isInstanceOf(ApiException.class);
        assertThat(entries.findById(id).orElseThrow().getInvoiceLineId()).isNull();
        for (String table : new String[]{"invoices", "invoice_lines", "package_payments", "payment_orders", "payments"}) {
            assertThat(jdbc.queryForObject("select count(*) from " + table, Integer.class)).as(table).isZero();
        }

        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CyclicBarrier(2);
            var first = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return service.pay(id, actor); });
            var second = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return service.pay(id, actor); });
            long code = first.get(20, TimeUnit.SECONDS).orderCode();
            assertThat(second.get(20, TimeUnit.SECONDS).orderCode()).isEqualTo(code);
            verify(payOs, times(2)).createLink(anyLong(), anyLong(), anyString(), anyString(), anyString(), anyLong());

            var body = json.readTree("""
                    {"data":{"orderCode":%d,"amount":12000,"code":"00","reference":"TX"},"signature":"ok"}
                    """.formatted(code));
            when(payOs.verifyWebhook(any(), eq("ok"))).thenReturn(true);
            when(payOs.getStatus(code)).thenReturn(new PayOsClient.Status("PAID", 12000, "TX"));
            var sync = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); return service.sync(code, actor); });
            var callback = pool.submit(() -> { start.await(10, TimeUnit.SECONDS); service.webhook(body); return null; });
            callback.get(20, TimeUnit.SECONDS);
            assertThat(sync.get(20, TimeUnit.SECONDS).status()).isEqualTo("PAID");
        }
        assertThat(jdbc.queryForObject("select count(*) from payment_orders", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("select count(*) from payments", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("""
                select count(*) from invoices i join payment_orders o on o.invoice_id=i.id
                join payments p on p.id=o.payment_id and p.invoice_id=i.id
                where i.paid_amount=i.total_amount and i.paid_amount=12000 and i.status='PAID'
                  and o.status='PAID' and p.reference='TX'
                """, Integer.class)).isOne();
    }
}
