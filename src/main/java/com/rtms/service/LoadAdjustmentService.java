package com.rtms.service;

import com.rtms.entity.Horse;
import com.rtms.entity.TrainingSession;
import com.rtms.repository.ThresholdAlertRepository;
import com.rtms.repository.TrainingSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * BR-62: đề xuất đưa ngựa về giai đoạn thấp hơn hoặc Hồi phục khi điểm đánh giá 3 buổi gần nhất thấp, hoặc khi có từ 2 cảnh báo
 * chỉ số trong 7 ngày. Chỉ thông báo cho Head Trainer (mỗi nguyên nhân tối đa một lần trong 7 ngày); không bao giờ tự đổi giáo án.
 */
@Service
@RequiredArgsConstructor
public class LoadAdjustmentService {

    static final int RATINGS_CONSIDERED = 3;
    static final int ALERTS_THRESHOLD = 2;
    static final int WINDOW_DAYS = 7;
    private static final String LINK_PLANS = "/training/plans";

    private final TrainingSessionRepository sessions;
    private final ThresholdAlertRepository alerts;
    private final TrainingSettings settings;
    private final TrainingNotifier notifier;

    /** Gọi sau khi một buổi được đánh giá và sau khi một cảnh báo mới được tạo. @return số đề xuất vừa gửi (0-2) */
    @Transactional
    public int evaluate(Horse horse) {
        if (horse.getTrainer() == null) return 0;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime since = now.minusDays(WINDOW_DAYS);
        int sent = 0;

        BigDecimal average = averageOfLastRatings(horse.getId());
        if (average != null && average.compareTo(settings.lowRatingAvg()) <= 0) {
            sent += send(horse, "điểm đánh giá thấp", "điểm đánh giá trung bình " + RATINGS_CONSIDERED
                    + " buổi gần nhất là " + average.stripTrailingZeros().toPlainString(), since);
        }
        long recentAlerts = alerts.countSince(horse.getId(), since);
        if (recentAlerts >= ALERTS_THRESHOLD) {
            sent += send(horse, "nhiều cảnh báo chỉ số", "có " + recentAlerts + " cảnh báo chỉ số trong " + WINDOW_DAYS
                    + " ngày qua", since);
        }
        return sent;
    }

    /** Trung bình điểm của 3 buổi đã đánh giá gần nhất; null nếu chưa đủ 3 buổi. */
    BigDecimal averageOfLastRatings(Long horseId) {
        List<TrainingSession> last = sessions.findTop3ByPlan_Horse_IdAndRatingIsNotNullOrderByEvaluatedAtDescIdDesc(horseId);
        if (last.size() < RATINGS_CONSIDERED) return null;
        int total = last.stream().mapToInt(TrainingSession::getRating).sum();
        return BigDecimal.valueOf(total).divide(BigDecimal.valueOf(last.size()), 2, RoundingMode.HALF_UP);
    }

    private int send(Horse horse, String cause, String detail, LocalDateTime since) {
        String title = "Đề xuất hạ giai đoạn huấn luyện cho " + horse.getName() + " (" + cause + ")";
        String content = "Ngựa " + horse.getName() + ": " + detail + ". Hãy cân nhắc chuyển sang giai đoạn thấp hơn hoặc "
                + "Hồi phục. Hệ thống không tự thay đổi giáo án, quyết định thuộc về Head Trainer.";
        return notifier.notifyOnce(horse.getTrainer(), title, content, LINK_PLANS, since) ? 1 : 0;
    }
}
