package com.rtms.service;

import com.rtms.exception.ApiException;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * CloudinaryService giả cho test: ghi lại mọi asset đã up và đã xoá (theo thứ tự) để kiểm chứng tính nguyên tử,
 * có thể cho lần up thứ N thất bại và gắn hook chạy sau mỗi lần up (dùng cho test đồng thời).
 * Dùng bằng {@code @Import(FakeCloudinaryService.Config.class)}; gọi {@link #reset()} đầu mỗi test.
 */
public class FakeCloudinaryService implements CloudinaryService {

    private final List<Asset> uploaded = Collections.synchronizedList(new ArrayList<>());
    private final List<Asset> deleted = Collections.synchronizedList(new ArrayList<>());
    private final List<String> uploadedNames = Collections.synchronizedList(new ArrayList<>());
    private final java.util.concurrent.atomic.AtomicInteger videoAttempts = new java.util.concurrent.atomic.AtomicInteger();
    private volatile int failOnVideoUpload = -1;
    private volatile Consumer<Asset> afterVideoUpload;

    public void reset() {
        uploaded.clear();
        deleted.clear();
        uploadedNames.clear();
        failOnVideoUpload = -1;
        videoAttempts.set(0);
        afterVideoUpload = null;
    }

    /** Lần up video thứ n (đếm từ 1, tính từ lúc reset) ném 502. */
    public void failOnVideoUpload(int n) {
        failOnVideoUpload = n;
    }

    public void afterVideoUpload(Consumer<Asset> hook) {
        afterVideoUpload = hook;
    }

    public List<Asset> uploaded() {
        synchronized (uploaded) {
            return List.copyOf(uploaded);
        }
    }

    public List<Asset> deleted() {
        synchronized (deleted) {
            return List.copyOf(deleted);
        }
    }

    /** Tên file gốc của từng file đã up, theo thứ tự up. */
    public List<String> uploadedOriginalNames() {
        synchronized (uploadedNames) {
            return List.copyOf(uploadedNames);
        }
    }

    /** Asset đã up mà chưa bị xoá. */
    public List<Asset> alive() {
        List<Asset> alive = new ArrayList<>(uploaded());
        alive.removeAll(deleted());
        return alive;
    }

    @Override
    public Asset upload(MultipartFile file, boolean photo) {
        String id = UUID.randomUUID().toString();
        Asset a = new Asset("https://res.cloudinary.test/demo/" + (photo ? "image" : "raw") + "/upload/" + id,
                "rtms/other/" + id, photo ? "image" : "raw");
        uploaded.add(a);
        return a;
    }

    public Asset uploadVideo(MultipartFile file) {
        if (videoAttempts.incrementAndGet() == failOnVideoUpload) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Cloudinary lỗi giả lập.");
        }
        String id = UUID.randomUUID().toString();
        Asset a = new Asset("https://res.cloudinary.test/demo/video/upload/rtms/training/videos/" + id + ".mp4",
                "rtms/training/videos/" + id, "video");
        uploaded.add(a);
        uploadedNames.add(file.getOriginalFilename());
        Consumer<Asset> hook = afterVideoUpload;
        if (hook != null) hook.accept(a);
        return a;
    }

    @Override
    public void delete(Asset asset) {
        deleted.add(asset);
    }

    @Override
    public void trackReplacement(Asset uploaded, Asset previous) {
    }

    @Override
    public Resource open(String url) {
        return new ByteArrayResource(new byte[0]);
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        public FakeCloudinaryService fakeCloudinaryService() {
            return new FakeCloudinaryService();
        }
    }
}
