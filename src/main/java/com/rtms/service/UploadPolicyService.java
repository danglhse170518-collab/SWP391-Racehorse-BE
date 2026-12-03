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
    private final long maxFileBytes;
    private final long maxRequestBytes;

    public UploadPolicyService(MultipartProperties properties) {
        maxFileBytes = properties.getMaxFileSize().toBytes();
        maxRequestBytes = properties.getMaxRequestSize().toBytes();
        if (maxFileBytes <= 0 || maxRequestBytes <= maxFileBytes) {
            throw new IllegalArgumentException("spring.servlet.multipart.max-file-size phải lớn hơn 0; max-request-size phải lớn hơn max-file-size để chứa phần dữ liệu multipart.");
        }
    }

    public record Limits(long maxFileBytes, long maxRequestBytes, List<String> photoTypes) {}

    public Limits limits() {
        return new Limits(maxFileBytes, maxRequestBytes, List.of("image/jpeg", "image/png", "image/webp"));
    }

    public String fileLimitLabel() {
        if (maxFileBytes % (1024 * 1024) == 0) return maxFileBytes / (1024 * 1024) + " MB";
        if (maxFileBytes % 1024 == 0) return maxFileBytes / 1024 + " KB";
        return maxFileBytes + " byte";
    }

    public void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("File phải có dữ liệu.");
        if (file.getSize() > maxFileBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "File vượt quá dung lượng cho phép (" + fileLimitLabel() + ").");
        }
    }
}
