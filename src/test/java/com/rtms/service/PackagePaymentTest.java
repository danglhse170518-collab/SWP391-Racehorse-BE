package com.rtms.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.enums.CostCategory;
import com.rtms.entity.enums.RoleCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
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
    @MockitoBean PayOsClient payOs;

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
