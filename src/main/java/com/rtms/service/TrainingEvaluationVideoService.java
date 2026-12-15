package com.rtms.service;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Đánh giá buổi tập kèm file video. Cố ý KHÔNG @Transactional: kiểm tra sớm và lưu đánh giá là hai giao dịch riêng, để không
 * giữ khoá dòng ngựa trong lúc gọi Cloudinary. Lỗi ở bất kỳ bước nào thì xoá các video đã tải lên (nguyên tử).
 */
@Service
@RequiredArgsConstructor
public class TrainingEvaluationVideoService {

    private static final Logger log = LoggerFactory.getLogger(TrainingEvaluationVideoService.class);

    private final TrainingSessionService sessionService;
    private final VideoUploadValidator validator;
    private final CloudinaryService cloudinary;

    public TrainingSessionResponse evaluate(Long id, Integer rating, String comment, List<MultipartFile> videos, AuthUser user) {
        if (rating == null || rating < 1 || rating > 5) {
            throw ApiException.badRequest("Điểm đánh giá từ 1 đến 5.");
        }
        if (comment != null && comment.length() > 1000) {
            throw ApiException.badRequest("Nhận xét tối đa 1000 ký tự.");
        }
        if (videos == null || videos.isEmpty() || videos.size() > UploadPolicyService.MAX_VIDEO_FILES) {
            throw ApiException.badRequest("Cần đính kèm từ 1 đến " + UploadPolicyService.MAX_VIDEO_FILES + " video.");
        }
        sessionService.precheckEvaluate(id, user);
        validator.validate(videos);

        List<CloudinaryService.Asset> stored = new ArrayList<>();
        try {
            for (MultipartFile video : videos) {
                stored.add(cloudinary.uploadVideo(video));
            }
            return sessionService.evaluate(id, new EvaluateSessionRequest(rating, comment, null), user,
                    stored.stream().map(CloudinaryService.Asset::url).toList());
        } catch (RuntimeException | Error e) {
            stored.forEach(this::discard);
            throw e;
        }
    }

    private void discard(CloudinaryService.Asset asset) {
        try {
            cloudinary.delete(asset);
        } catch (Exception e) {
            log.error("Không xoá được video mồ côi {}", asset.publicId(), e);
        }
    }
}
