package com.rtms.service;

import org.springframework.web.multipart.MultipartFile;

public interface CloudinaryService {
    record Asset(String url, String publicId, String resourceType) {}

    Asset upload(MultipartFile file, boolean photo);

    /** Tải một video đánh giá lên Cloudinary (resource type video, tên UUID, thư mục rtms/training/videos). Người gọi đã kiểm tra nội dung. */
    Asset uploadVideo(MultipartFile file);

    void delete(Asset asset);

    void trackReplacement(Asset uploaded, Asset previous);

    /** Tải nội dung một file đã upload (chỉ URL Cloudinary của tài khoản này) để trả qua API có kiểm tra quyền. */
    org.springframework.core.io.Resource open(String url);
}
