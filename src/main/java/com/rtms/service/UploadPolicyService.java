package com.rtms.service;

import com.rtms.exception.ApiException;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Uses the same parsed size settings as Spring's multipart request handling. */
@Service
public class UploadPolicyService {
    private static final long MAX_HORSE_DOCUMENT_BYTES = 50L * 1024 * 1024;
    private final long maxFileBytes;
    private final long maxRequestBytes;

    public UploadPolicyService(MultipartProperties properties) {
        maxFileBytes = properties.getMaxFileSize().toBytes();
        maxRequestBytes = properties.getMaxRequestSize().toBytes();
        if (maxFileBytes < -1 || maxFileBytes == 0 || maxRequestBytes < -1 || maxRequestBytes == 0
                || (maxFileBytes > 0 && maxRequestBytes > 0 && maxRequestBytes <= maxFileBytes)) {
            throw new IllegalArgumentException("Giới hạn upload phải là -1 hoặc số dương. Khi cấu hình cả hai giới hạn, max-request-size phải lớn hơn max-file-size.");
        }
    }

    public record Limits(long maxFileBytes, long maxRequestBytes, List<String> photoTypes) {}

    public Limits limits() {
        return new Limits(maxFileBytes, maxRequestBytes, List.of("image/jpeg", "image/png", "image/webp"));
    }

    public String fileLimitLabel() {
        return limitLabel(maxFileBytes);
    }

    public String requestLimitLabel() {
        return limitLabel(maxRequestBytes);
    }

    private static String limitLabel(long bytes) {
        if (bytes == -1) return "không giới hạn";
        if (bytes % (1024 * 1024) == 0) return bytes / (1024 * 1024) + " MB";
        if (bytes % 1024 == 0) return bytes / 1024 + " KB";
        return bytes + " byte";
    }

    public void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("File phải có dữ liệu.");
        if (maxFileBytes > 0 && file.getSize() > maxFileBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "File vượt quá dung lượng cho phép (" + fileLimitLabel() + ").");
        }
    }

    public void validateHorseDocument(MultipartFile file) {
        validateFile(file);
        if (file.getSize() > MAX_HORSE_DOCUMENT_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Giấy tờ ngựa vượt quá " + limitLabel(MAX_HORSE_DOCUMENT_BYTES) + ".");
        }
    }
}
