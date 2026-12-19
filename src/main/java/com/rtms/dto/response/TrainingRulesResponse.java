package com.rtms.dto.response;

import java.time.LocalTime;
import java.util.List;

/** Các giá trị luật huấn luyện đang áp dụng, đọc từ chính nơi các luật kiểm tra để FE không phải sao chép hằng số. */
public record TrainingRulesResponse(Range distanceM, List<Shift> shifts, int minAgeHeavyYears, int minHoursBetweenHeavy,
                                    MixWarning intensityMixWarning, List<String> workoutTypes, int startEarlyMinutes,
                                    int maxRunsPerSession) {

    public record Range(int min, int max) { }

    public record Shift(String code, LocalTime start, LocalTime end) { }

    /** Chỉ so tỷ lệ Nhẹ/Vừa/Nặng khi giáo án có từ minSessions buổi, và cảnh báo khi lệch quá maxDeviationPct điểm phần trăm. */
    public record MixWarning(int minSessions, int maxDeviationPct) { }
}
