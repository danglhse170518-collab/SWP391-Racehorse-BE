package com.rtms.service;

import com.rtms.config.AppProperties;
import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Lưu file upload dưới thư mục app.upload.dir. Người làm: BE2. */
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final AppProperties props;

    /** path: đường dẫn tương đối trong thư mục upload, lưu vào DB. */
    public record StoredFile(String path, String originalName, String contentType) {}

    /**
     * TODO BE2:
     * - file rỗng → "Vui lòng chọn file cần tải lên."
     * - chỉ PDF, JPG, PNG (kiểm tra cả đuôi file và vài byte đầu) → "Chỉ nhận file PDF, JPG hoặc PNG."
     * - tối đa app.upload.max-document-bytes (10 MB)
     * - lưu tên ngẫu nhiên (UUID) trong thư mục con folder, chặn đường dẫn kiểu "../"
     */
    public StoredFile storeDocument(MultipartFile file, String folder) {
        throw ApiException.todo("BE2", "Lưu file giấy tờ");
    }

    /** TODO BE2: không có → notFound "Không tìm thấy file." */
    public Resource load(String relativePath) {
        throw ApiException.todo("BE2", "Đọc file giấy tờ");
    }

    /** TODO BE2: xoá file, không báo lỗi nếu file đã mất. */
    public void delete(String relativePath) {
        throw ApiException.todo("BE2", "Xoá file giấy tờ");
    }
}
