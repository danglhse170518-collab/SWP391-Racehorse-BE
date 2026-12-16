package com.rtms.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.entity.ContractSignature;
import com.rtms.entity.ContractTerms;
import com.rtms.entity.enums.ContractSignerRole;
import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ContractDocument {

    private final ObjectMapper mapper;
    private final ContractPdfService pdf;

    public record Party(Long id, String name, String email, String phone, String address) {}
    public record HorseInfo(Long id, String code, String name, String microchipId) {}
    public record Snapshot(ContractTerms terms, Party representative, Party owner, HorseInfo horse) {}

    String serialize(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể lưu nội dung hợp đồng.", e);
        }
    }

    <T> T deserialize(String value, Class<T> type) {
        try {
            return mapper.readValue(value, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể đọc nội dung hợp đồng.", e);
        }
    }

    static String sha256(String value) {
        return sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    byte[] signedPdf(Long contractId, int version, String contentHash, Snapshot snapshot,
                     List<ContractSignature> signatures) {
        var terms = snapshot.terms();
        var club = snapshot.representative();
        var owner = snapshot.owner();
        var horse = snapshot.horse();
        var sections = List.of(
                section("Thông tin hai bên",
                        "Câu lạc bộ: " + terms.clubName(),
                        "Đại diện CLB: " + club.name() + " | Email: " + shown(club.email())
                                + " | Số điện thoại: " + shown(club.phone()),
                        "Chủ ngựa: " + owner.name() + " | Email: " + shown(owner.email())
                                + " | Số điện thoại: " + shown(owner.phone()),
                        "Địa chỉ chủ ngựa: " + shown(owner.address())),
                section("Thông tin ngựa", horse.name() + " | Mã ngựa: " + shown(horse.code())
                        + " | Microchip: " + shown(horse.microchipId())),
                section("Chi phí và thời hạn",
                        "Thời hạn gửi ngựa: " + terms.startsOn() + " đến " + terms.endsOn(),
                        "Phí chăm sóc: " + terms.careFee().toPlainString() + " VNĐ",
                        "Phí huấn luyện: " + terms.trainingFee().toPlainString() + " VNĐ",
                        terms.paymentTerms()),
                section("Trách nhiệm của CLB", terms.clubResponsibilities()),
                section("Trách nhiệm của chủ ngựa", terms.ownerResponsibilities()),
                section("Chăm sóc và điều trị thú y", terms.veterinaryTerms()),
                section("Bồi thường thiệt hại", terms.compensationTerms()),
                section("Ủy quyền xử lý cấp cứu",
                        terms.emergencyConsent()
                                ? "Có ủy quyền. Hạn mức: " + terms.emergencyCostLimit().toPlainString() + " VNĐ"
                                : "Chủ ngựa không cấp ủy quyền xử lý cấp cứu trong hợp đồng này.",
                        "Liên hệ khẩn cấp: " + shown(terms.emergencyContactName()) + " | "
                                + shown(terms.emergencyContactPhone())),
                section("Chấm dứt hợp đồng", terms.terminationTerms()),
                section("Xác nhận khi ký", AdmissionContractService.ACCEPTED_TERMS));
        return pdf.render(contractId, version, contentHash, sections, signatures.stream()
                .map(signature -> new ContractPdfService.Signature(
                        signature.getSignerRole() == ContractSignerRole.OWNER ? "Chủ ngựa" : "Đại diện CLB",
                        signature.getSignerName(), signature.getSignedAt(), signature.getSignatureImage()))
                .toList());
    }

    Snapshot frozenSnapshot(String json, String contentHash) {
        if (!sha256(json).equals(contentHash)) {
            throw ApiException.conflict("Mã băm nội dung phiên bản hợp đồng không khớp.");
        }
        return deserialize(json, Snapshot.class);
    }

    private static ContractPdfService.Section section(String title, String... lines) {
        return new ContractPdfService.Section(title, List.of(lines));
    }

    private static String shown(String value) {
        return value == null || value.isBlank() ? "Chưa cung cấp" : value;
    }
}
