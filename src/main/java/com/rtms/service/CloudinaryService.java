package com.rtms.service;

import org.springframework.web.multipart.MultipartFile;

public interface CloudinaryService {
    record Asset(String url, String publicId, String resourceType) {}

    Asset upload(MultipartFile file, boolean photo);

    void delete(Asset asset);

    void trackReplacement(Asset uploaded, Asset previous);

    /** Tải nội dung một file đã upload (chỉ URL Cloudinary của tài khoản này) để trả qua API có kiểm tra quyền. */
    org.springframework.core.io.Resource open(String url);
}
