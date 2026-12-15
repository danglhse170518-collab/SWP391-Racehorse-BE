package com.rtms.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rtms.exception.ApiException;
import com.rtms.service.UploadPolicyService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Mã lỗi `code` ở body lỗi: chỉ có khi lỗi mang mã; lỗi thường giữ nguyên body cũ. */
class ApiErrorCodeTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(mock(UploadPolicyService.class));
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    private JsonNode body(ApiException e) throws Exception {
        return json.readTree(json.writeValueAsString(handler.handleApi(e).getBody()));
    }

    @Test
    void codedErrorCarriesTheCode() throws Exception {
        JsonNode b = body(ApiException.conflict("SHIFT_FULL", "Ca đã đủ ngựa."));
        assertThat(b.get("status").asInt()).isEqualTo(409);
        assertThat(b.get("code").asText()).isEqualTo("SHIFT_FULL");
        assertThat(b.get("message").asText()).isEqualTo("Ca đã đủ ngựa.");
    }

    @Test
    void ordinaryErrorHasNoCodeField() throws Exception {
        JsonNode b = body(ApiException.badRequest("Sai dữ liệu."));
        assertThat(b.has("code")).isFalse();
        assertThat(b.get("message").asText()).isEqualTo("Sai dữ liệu.");
        assertThat(body(ApiException.conflict("Trùng.")).has("code")).isFalse();
    }
}
