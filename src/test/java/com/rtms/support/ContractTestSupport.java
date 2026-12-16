package com.rtms.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static java.util.Map.entry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public final class ContractTestSupport {

    private ContractTestSupport() {}

    public static Map<String, Object> terms() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        return new HashMap<>(Map.ofEntries(
                entry("clubName", "Câu lạc bộ Ánh Dương"),
                entry("startsOn", today.toString()),
                entry("endsOn", today.plusMonths(6).toString()),
                entry("signBy", today.plusDays(5).toString()),
                entry("careFee", 2_000_000),
                entry("trainingFee", 1_000_000),
                entry("veterinaryTerms", "Liên hệ bác sĩ thú y khi phát sinh sự cố."),
                entry("paymentTerms", "Thanh toán hằng tháng theo thỏa thuận."),
                entry("clubResponsibilities", "Cung cấp thức ăn, nước uống và chuồng trại phù hợp."),
                entry("ownerResponsibilities", "Khai báo chính xác tiền sử bệnh và thanh toán đúng hạn."),
                entry("compensationTerms", "Xác định trách nhiệm theo nguyên nhân và chứng cứ."),
                entry("emergencyConsent", true),
                entry("emergencyCostLimit", 5_000_000),
                entry("emergencyContactName", "Nguyễn Văn An"),
                entry("emergencyContactPhone", "0901234567"),
                entry("terminationTerms", "Hai bên bàn giao ngựa và hồ sơ khi kết thúc.")
        ));
    }

    public static Map<String, Object> signPayload(JsonNode version) {
        return new HashMap<>(Map.of("versionId", version.path("id").asLong(),
                "contentHash", version.path("contentHash").asText(),
                "signaturePng", "data:image/png;base64," + Base64.getEncoder().encodeToString(signaturePng()),
                "acknowledgesResponsibilities", true,
                "acceptsCompensation", true,
                "acceptsContract", true));
    }

    public static byte[] signaturePng() {
        var image = new BufferedImage(240, 80, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(Color.BLACK);
            graphics.setStroke(new BasicStroke(4));
            graphics.drawPolyline(new int[]{20, 50, 61, 82, 116, 154, 220},
                    new int[]{62, 15, 54, 30, 57, 36, 52}, 7);
        } finally {
            graphics.dispose();
        }
        try (var output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static void signViaApi(MockMvc mvc, ObjectMapper json, long admissionId,
                                  String ownerAuthorization, String managerAuthorization) throws Exception {
        var created = mvc.perform(post("/api/admissions/{id}/contracts", admissionId)
                        .header("Authorization", managerAuthorization).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("terms", terms()))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode contract = json.readTree(created.getResponse().getContentAsByteArray());
        long contractId = contract.path("id").asLong();
        mvc.perform(post("/api/contracts/{id}/send", contractId).header("Authorization", managerAuthorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_OWNER"));
        String payload = json.writeValueAsString(signPayload(contract.path("version")));
        mvc.perform(post("/api/contracts/{id}/sign", contractId).header("Authorization", ownerAuthorization)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_MANAGER"));
        mvc.perform(post("/api/contracts/{id}/sign", contractId).header("Authorization", managerAuthorization)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SIGNED"));
    }
}
