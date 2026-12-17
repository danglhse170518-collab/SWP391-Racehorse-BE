package com.rtms.entity.enums;

import com.rtms.entity.TrainingSession;

import java.time.Duration;
import java.time.LocalDateTime;

/** Trạng thái nhập sinh hiệu của một buổi tập đã xong. RECORDED được ưu tiên khi có bất kỳ số đo nào. */
public enum VitalsStatus {
    NOT_REQUIRED, PENDING, RECORDED, OVERDUE;

    public static final Duration ENTRY_WINDOW = Duration.ofHours(24);

    /** Null khi buổi chưa DONE. */
    public static VitalsStatus of(TrainingSession s, boolean hasVitals, LocalDateTime now) {
        if (s.getStatus() != SessionStatus.DONE) return null;
        if (hasVitals) return RECORDED;
        if (!s.vitalsRequired()) return NOT_REQUIRED;
        return now.isAfter(deadline(s)) ? OVERDUE : PENDING;
    }

    /** Hạn nhập (24 giờ sau khi xong); null khi buổi không bắt buộc sinh hiệu hoặc chưa DONE. */
    public static LocalDateTime deadlineOrNull(TrainingSession s) {
        return s.getStatus() == SessionStatus.DONE && s.vitalsRequired() ? deadline(s) : null;
    }

    private static LocalDateTime deadline(TrainingSession s) {
        return s.vitalsAnchor().plus(ENTRY_WINDOW);
    }
}
