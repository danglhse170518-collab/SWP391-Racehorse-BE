package com.rtms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.exception.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Gọi API PayOS (tạo link QR, xem trạng thái) và kiểm tra chữ ký webhook. Key lấy từ biến môi trường
 * PAYOS_CLIENT_ID, PAYOS_API_KEY, PAYOS_CHECKSUM_KEY; không có key thì báo chưa cấu hình.
 */
@Slf4j
@Component
public class PayOsClient {

    private final String clientId;
    private final String apiKey;
    private final String checksumKey;
    private final RestClient http;
    private final ObjectMapper json;

    public record Link(String checkoutUrl, String qrCode, String paymentLinkId) {}

    public record Status(String status, long amountPaid, String reference) {}

    public PayOsClient(@Value("${PAYOS_CLIENT_ID:}") String clientId,
                       @Value("${PAYOS_API_KEY:}") String apiKey,
                       @Value("${PAYOS_CHECKSUM_KEY:}") String checksumKey,
                       @Value("${PAYOS_BASE_URL:https://api-merchant.payos.vn}") String baseUrl,
                       ObjectMapper json) {
        this.clientId = clientId.trim();
        this.apiKey = apiKey.trim();
        this.checksumKey = checksumKey.trim();
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(15_000);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("x-client-id", this.clientId).defaultHeader("x-api-key", this.apiKey).build();
    }

    public boolean configured() {
        return !clientId.isEmpty() && !apiKey.isEmpty() && !checksumKey.isEmpty();
    }

    public Link createLink(long orderCode, long amount, String description, String returnUrl, String cancelUrl,
                           long expiredAtEpochSeconds) {
        requireConfigured();
        String signature = hmac(checksumKey, "amount=" + amount + "&cancelUrl=" + cancelUrl + "&description=" + description
                + "&orderCode=" + orderCode + "&returnUrl=" + returnUrl);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orderCode", orderCode);
        body.put("amount", amount);
        body.put("description", description);
        body.put("returnUrl", returnUrl);
        body.put("cancelUrl", cancelUrl);
        body.put("expiredAt", expiredAtEpochSeconds);
        body.put("signature", signature);
        JsonNode data = call(() -> http.post().uri("/v2/payment-requests").contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().body(String.class));
        return new Link(data.path("checkoutUrl").asText(null), data.path("qrCode").asText(null),
                data.path("paymentLinkId").asText(null));
    }

    public Status getStatus(long orderCode) {
        requireConfigured();
        JsonNode data = call(() -> http.get().uri("/v2/payment-requests/{id}", orderCode).retrieve().body(String.class));
        JsonNode tx = data.path("transactions");
        String reference = tx.isArray() && !tx.isEmpty() ? tx.get(0).path("reference").asText(null) : null;
        return new Status(data.path("status").asText(""), data.path("amountPaid").asLong(0), reference);
    }

    /** Chữ ký webhook: HMAC-SHA256 của các trường data xếp theo tên, dạng key=value nối bằng &. */
    public boolean verifyWebhook(JsonNode data, String signature) {
        if (!configured() || data == null || !data.isObject() || signature == null) return false;
        return MessageDigestEquals.equal(hmac(checksumKey, dataString(data)), signature.trim().toLowerCase());
    }

    static String dataString(JsonNode data) {
        List<String> keys = new ArrayList<>();
        data.fieldNames().forEachRemaining(keys::add);
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            JsonNode v = data.get(k);
            String value = v == null || v.isNull() || v.isMissingNode() ? "" : v.isValueNode() ? v.asText() : v.toString();
            if (!sb.isEmpty()) sb.append('&');
            sb.append(k).append('=').append(value);
        }
        return sb.toString();
    }

    static String hmac(String key, String text) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void requireConfigured() {
        if (!configured()) throw ApiException.conflict("PAYOS_NOT_CONFIGURED", "Chưa cấu hình PayOS, vui lòng liên hệ trung tâm.");
    }

    private JsonNode call(java.util.function.Supplier<String> request) {
        String raw;
        try {
            raw = request.get();
        } catch (RuntimeException e) {
            log.warn("PayOS request failed: {}", e.getMessage());
            throw ApiException.conflict("PAYOS_ERROR", "Không kết nối được PayOS, vui lòng thử lại.");
        }
        try {
            JsonNode root = json.readTree(raw);
            if (!"00".equals(root.path("code").asText())) {
                log.warn("PayOS error {}: {}", root.path("code").asText(), root.path("desc").asText());
                throw ApiException.conflict("PAYOS_ERROR", "PayOS từ chối: " + root.path("desc").asText());
            }
            return root.path("data");
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw ApiException.conflict("PAYOS_ERROR", "PayOS trả về dữ liệu không đọc được.");
        }
    }

    private static final class MessageDigestEquals {
        static boolean equal(String a, String b) {
            return java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
        }
    }
}
