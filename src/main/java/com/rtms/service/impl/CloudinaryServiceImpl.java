package com.rtms.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rtms.exception.ApiException;
import com.rtms.service.CloudinaryService;
import com.rtms.service.UploadPolicyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class CloudinaryServiceImpl implements CloudinaryService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryServiceImpl.class);
    private static final ObjectMapper errorJson = new ObjectMapper();

    private final String cloud;
    private final String key;
    private final String secret;
    private final RestClient client;
    /** Video lớn cần thời gian đọc dài hơn ảnh. */
    private final RestClient videoClient;
    private final UploadPolicyService uploadPolicy;

    public CloudinaryServiceImpl(@Value("${cloudinary.cloud-name:}") String cloud,
                                 @Value("${cloudinary.api-key:}") String key,
                                 @Value("${cloudinary.api-secret:}") String secret,
                                 UploadPolicyService uploadPolicy) {
        this.cloud = cloud;
        this.key = key;
        this.secret = secret;
        this.uploadPolicy = uploadPolicy;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(30000);
        this.client = RestClient.builder().requestFactory(factory).build();
        var videoFactory = new SimpleClientHttpRequestFactory();
        videoFactory.setConnectTimeout(10000);
        videoFactory.setReadTimeout(300000);
        // Không gom cả video vào bộ nhớ (Render Free chỉ có 512 MB).
        videoFactory.setBufferRequestBody(false);
        this.videoClient = RestClient.builder().requestFactory(videoFactory).build();
    }

    @Override
    public Asset upload(MultipartFile file, boolean photo) {
        if (cloud.isBlank() || key.isBlank() || secret.isBlank()
                || cloud.equals("your-cloud-name") || key.equals("your-api-key") || secret.equals("your-api-secret")) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cloudinary chưa được cấu hình bằng thông tin thật. Hãy kiểm tra mục cloudinary trong application-local.yml và khởi động lại backend.");
        }
        if (photo) uploadPolicy.validateFile(file);
        else uploadPolicy.validateHorseDocument(file);
        String type = file.getContentType();
        boolean image = Set.of("image/jpeg", "image/png", "image/webp").contains(type == null ? "" : type);
        if (!image && (photo || !"application/pdf".equals(type))) {
            throw ApiException.badRequest("Chỉ hỗ trợ JPG, PNG, WEBP" + (photo ? "." : " và PDF."));
        }
        String resource = photo ? "image" : "raw";
        try {
            byte[] data;
            try (var input = file.getInputStream()) {
                data = input.readNBytes(13);
            }
            boolean valid = type != null && switch (type) {
                case "image/jpeg" -> data.length > 2
                        && (data[0] & 255) == 255 && (data[1] & 255) == 216 && (data[2] & 255) == 255;
                case "image/png" -> data.length > 8
                        && Arrays.equals(Arrays.copyOf(data, 8), new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
                case "image/webp" -> data.length > 12
                        && new String(data, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                        && new String(data, 8, 4, StandardCharsets.US_ASCII).equals("WEBP");
                case "application/pdf" -> data.length > 5
                        && new String(data, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-");
                default -> false;
            };
            if (!valid) {
                throw ApiException.badRequest("Nội dung file không đúng định dạng.");
            }
            var body = new LinkedMultiValueMap<String, Object>();
            String timestamp = Long.toString(Instant.now().getEpochSecond());
            String folder = photo ? "rtms/horses/photos" : "rtms/horses/documents";
            String filename = photo ? "photo" : "document" + (image ? ".img" : ".pdf");
            var fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(MediaType.parseMediaType(type));
            fileHeaders.setContentDisposition(ContentDisposition.formData().name("file").filename(filename).build());
            body.add("file", new HttpEntity<>(file.getResource(), fileHeaders));
            body.add("folder", folder);
            body.add("timestamp", timestamp);
            body.add("api_key", key);
            body.add("signature", sign("folder=" + folder + "&timestamp=" + timestamp));
            Map<?, ?> result = client.post()
                    .uri("https://api.cloudinary.com/v1_1/{cloud}/{resource}/upload", cloud, resource)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            if (result == null
                    || !(result.get("secure_url") instanceof String url)
                    || !(result.get("public_id") instanceof String id)) {
                throw new IllegalStateException("Missing upload result");
            }
            return new Asset(url, id, resource);
        } catch (ApiException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.warn("Cloudinary upload rejected with HTTP {}", e.getStatusCode().value());
            if (providerFileTooLarge(e)) {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE,
                        "Cloudinary từ chối file vì vượt giới hạn dung lượng của tài khoản. Hãy kiểm tra gói Cloudinary hoặc chọn file nhỏ hơn.");
            }
            String message = switch (e.getStatusCode().value()) {
                case 401 -> "Cloudinary từ chối xác thực. Hãy kiểm tra Cloud name, API key và API secret của cùng một tài khoản.";
                case 403 -> "API key Cloudinary không có quyền tải file lên. Hãy cấp quyền tạo ảnh (create/upload) và quyền truy cập thư mục rtms/horses cho key trong Cloudinary.";
                case 404 -> "Không tìm thấy dịch vụ upload Cloudinary. Hãy kiểm tra Cloud name.";
                default -> "Cloudinary từ chối tải ảnh (HTTP " + e.getStatusCode().value() + "). Hãy kiểm tra cấu hình và file tải lên.";
            };
            throw new ApiException(HttpStatus.BAD_GATEWAY, message);
        } catch (Exception e) {
            log.warn("Cloudinary upload failed ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Không tải được file lên Cloudinary. Hãy kiểm tra kết nối mạng, cấu hình và thử lại.");
        }
    }

    @Override
    public Asset uploadVideo(MultipartFile file) {
        if (cloud.isBlank() || key.isBlank() || secret.isBlank()
                || cloud.equals("your-cloud-name") || key.equals("your-api-key") || secret.equals("your-api-secret")) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cloudinary chưa được cấu hình bằng thông tin thật. Hãy kiểm tra mục cloudinary trong application-local.yml và khởi động lại backend.");
        }
        try {
            String type = file.getContentType() == null ? "video/mp4" : file.getContentType().split(";")[0].trim();
            String folder = "rtms/training/videos";
            String publicId = java.util.UUID.randomUUID().toString();
            String timestamp = Long.toString(Instant.now().getEpochSecond());
            var fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(MediaType.parseMediaType(type));
            fileHeaders.setContentDisposition(ContentDisposition.formData().name("file").filename(publicId).build());
            var body = new LinkedMultiValueMap<String, Object>();
            body.add("file", new HttpEntity<>(file.getResource(), fileHeaders));
            body.add("folder", folder);
            body.add("public_id", publicId);
            body.add("timestamp", timestamp);
            body.add("api_key", key);
            body.add("signature", sign("folder=" + folder + "&public_id=" + publicId + "&timestamp=" + timestamp));
            Map<?, ?> result = videoClient.post()
                    .uri("https://api.cloudinary.com/v1_1/{cloud}/video/upload", cloud)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            if (result == null
                    || !(result.get("secure_url") instanceof String url) || !url.startsWith("https://")
                    || !(result.get("public_id") instanceof String id)) {
                throw new IllegalStateException("Missing upload result");
            }
            return new Asset(url, id, "video");
        } catch (ApiException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.warn("Cloudinary video upload rejected with HTTP {}", e.getStatusCode().value());
            if (providerFileTooLarge(e)) {
                throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE,
                        "Cloudinary từ chối video vì vượt giới hạn dung lượng của tài khoản. Hãy kiểm tra gói Cloudinary hoặc chọn video nhỏ hơn.");
            }
            String message = switch (e.getStatusCode().value()) {
                case 401 -> "Cloudinary từ chối xác thực. Hãy kiểm tra Cloud name, API key và API secret của cùng một tài khoản.";
                case 403 -> "API key Cloudinary không có quyền tải video lên. Hãy cấp quyền tạo (create/upload) và quyền truy cập thư mục rtms/training cho key trong Cloudinary.";
                case 404 -> "Không tìm thấy dịch vụ upload Cloudinary. Hãy kiểm tra Cloud name.";
                default -> "Cloudinary từ chối tải video (HTTP " + e.getStatusCode().value() + "). Hãy kiểm tra cấu hình và file tải lên.";
            };
            throw new ApiException(HttpStatus.BAD_GATEWAY, message);
        } catch (Exception e) {
            log.warn("Cloudinary video upload failed ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "Không tải được video lên Cloudinary. Hãy kiểm tra kết nối mạng, cấu hình và thử lại.");
        }
    }

    private boolean providerFileTooLarge(RestClientResponseException error) {
        if (error.getStatusCode().value() == 413) {
            return true;
        }
        if (error.getStatusCode().value() != 400) {
            return false;
        }
        try {
            String body = error.getResponseBodyAsString();
            if (body.length() > 16384) {
                return false;
            }
            String message = errorJson.readTree(body).path("error").path("message").asText("")
                    .toLowerCase(Locale.ROOT);
            return message.contains("file size too large")
                    || message.contains("file is too large")
                    || message.contains("maximum file size")
                    || message.contains("maximum image size")
                    || message.contains("file too large");
        } catch (Exception ignored) {
            return false;
        }
    }

    private String sign(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-1").digest((value + secret).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void delete(Asset asset) {
        if (asset == null || asset.publicId() == null) {
            return;
        }
        var body = new LinkedMultiValueMap<String, String>();
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        body.add("public_id", asset.publicId());
        body.add("timestamp", timestamp);
        body.add("invalidate", "true");
        body.add("api_key", key);
        body.add("signature", sign("invalidate=true&public_id=" + asset.publicId() + "&timestamp=" + timestamp));
        client.post()
                .uri("https://api.cloudinary.com/v1_1/{cloud}/{resource}/destroy", cloud, asset.resourceType())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public org.springframework.core.io.Resource open(String url) {
        String prefix = "https://res.cloudinary.com/" + cloud + "/";
        if (url == null || cloud.isBlank() || !url.startsWith(prefix)) {
            throw ApiException.notFound("Không tìm thấy file.");
        }
        try {
            byte[] data = client.get().uri(java.net.URI.create(url)).retrieve().body(byte[].class);
            if (data == null) throw ApiException.notFound("Không tìm thấy file.");
            return new org.springframework.core.io.ByteArrayResource(data);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                // Tài khoản Cloudinary mới chặn phát PDF/ZIP qua link công khai: tải bằng API có chữ ký.
                byte[] data = signedDownload(url.substring(prefix.length()));
                if (data != null) return new org.springframework.core.io.ByteArrayResource(data);
            }
            log.warn("Cloudinary download failed with HTTP {}", e.getStatusCode().value());
            throw ApiException.notFound("Không tìm thấy file trên kho lưu trữ.");
        } catch (org.springframework.web.client.RestClientException e) {
            log.warn("Cloudinary download failed", e);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Không tải được file từ kho lưu trữ. Vui lòng thử lại.");
        }
    }

/**
     * Tải file qua API download có chữ ký (không bị giới hạn phát công khai). path: phần sau res.cloudinary.com/{cloud}/,
     * dạng {resource}/upload/v123/{publicId}[.ext]. Ảnh: public_id không có đuôi, đuôi đi vào format; raw: giữ cả đuôi.
     */
    private byte[] signedDownload(String path) {
        var m = java.util.regex.Pattern.compile("^(image|raw|video)/upload/(?:v\\d+/)?(.+)$").matcher(path);
        if (!m.matches()) return null;
        String resource = m.group(1);
        String publicId = java.net.URLDecoder.decode(m.group(2), StandardCharsets.UTF_8);
        String format = "";
        if (!"raw".equals(resource)) {
            int dot = publicId.lastIndexOf('.');
            if (dot > publicId.lastIndexOf('/')) {
                format = publicId.substring(dot + 1);
                publicId = publicId.substring(0, dot);
            }
        }
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String toSign = (format.isEmpty() ? "" : "format=" + format + "&") + "public_id=" + publicId
                + "&timestamp=" + timestamp + "&type=upload";
        var uri = org.springframework.web.util.UriComponentsBuilder
                .fromUriString("https://api.cloudinary.com/v1_1/{cloud}/{resource}/download")
                .queryParam("public_id", publicId).queryParam("timestamp", timestamp).queryParam("type", "upload")
                .queryParam("api_key", key).queryParam("signature", sign(toSign));
        if (!format.isEmpty()) uri.queryParam("format", format);
        try {
            return client.get().uri(uri.encode().buildAndExpand(cloud, resource).toUri()).retrieve().body(byte[].class);
        } catch (org.springframework.web.client.RestClientException e) {
            log.warn("Cloudinary signed download failed: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public void trackReplacement(Asset uploaded, Asset previous) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                Asset remove = status == STATUS_COMMITTED ? previous : uploaded;
                try {
                    delete(remove);
                } catch (Exception e) {
                    log.error("Cloudinary cleanup failed for {}", remove == null ? null : remove.publicId(), e);
                }
            }
        });
    }
}
