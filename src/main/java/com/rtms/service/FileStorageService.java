package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.exception.ApiException;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Lưu file upload vào thư mục cục bộ (app.upload.dir). Tên file do hệ thống sinh nên không bị path traversal.
 * SRS dự kiến dùng cloud storage: khi chuyển chỉ cần thay class này.
 */
@Service
public class FileStorageService {

    /** Đuôi file được phép cho giấy tờ (BR-53) → content type. */
    private static final Map<String, String> DOCUMENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png");

    private final Path root;
    private final long maxDocumentBytes;

    public FileStorageService(AppProperties props) {
        this.root = Path.of(props.upload().dir()).toAbsolutePath().normalize();
        this.maxDocumentBytes = props.upload().maxDocumentBytes();
    }

    public record StoredFile(String path, String originalName, String contentType) {}

    /** Kiểm tra file giấy tờ (PDF, JPG, PNG, tối đa 10 MB); trả về content type chuẩn theo đuôi file. */
    public String validateDocument(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn file cần tải lên.");
        }
        if (file.getSize() > maxDocumentBytes) {
            throw ApiException.badRequest("File vượt quá " + (maxDocumentBytes / 1024 / 1024) + " MB.");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String contentType = DOCUMENT_TYPES.get(extension(original));
        if (contentType == null) {
            throw ApiException.badRequest("Chỉ nhận file PDF, JPG hoặc PNG.");
        }
        return contentType;
    }

    /** Tên file gốc đã bỏ đường dẫn, tối đa 255 ký tự. */
    public static String originalName(MultipartFile file) {
        String name = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename().replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    /** Kiểm tra và lưu một file giấy tờ (PDF, JPG, PNG, tối đa 10 MB). */
    public StoredFile storeDocument(MultipartFile file, String folder) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Vui lòng chọn file cần tải lên.");
        }
        if (file.getSize() > maxDocumentBytes) {
            throw ApiException.badRequest("File vượt quá " + (maxDocumentBytes / 1024 / 1024) + " MB.");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = extension(original);
        String contentType = DOCUMENT_TYPES.get(ext);
        if (contentType == null) {
            throw ApiException.badRequest("Chỉ nhận file PDF, JPG hoặc PNG.");
        }
        String relative = folder + "/" + UUID.randomUUID() + "." + ext;
        Path target = root.resolve(relative).normalize();
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Không lưu được file " + relative, e);
        }
        return new StoredFile(relative, original, contentType);
    }

    public Resource load(String relativePath) {
        Path p = root.resolve(relativePath).normalize();
        if (!p.startsWith(root) || !Files.exists(p)) {
            throw ApiException.notFound("Không tìm thấy file.");
        }
        return new PathResource(p);
    }

    public void delete(String relativePath) {
        try {
            Path p = root.resolve(relativePath).normalize();
            if (p.startsWith(root)) Files.deleteIfExists(p);
        } catch (IOException ignored) {
            // File mồ côi không ảnh hưởng nghiệp vụ.
        }
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
