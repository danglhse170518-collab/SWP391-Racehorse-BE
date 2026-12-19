package com.rtms.entity.enums;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Loại bài tập của một buổi (training_sessions.workout_type). Mã ổn định để FE chọn kịch bản mô phỏng. */
public enum WorkoutType {
    ENDURANCE, SPEED, TRIAL;

    /** FE cũ ghép mã vào khối lượng dạng "MÃ | mô tả"; chỉ nhận khi MÃ hợp lệ. */
    private static final Pattern LEGACY = Pattern.compile("^\\s*(ENDURANCE|SPEED|TRIAL)\\s*\\|(.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** Loại bài và mô tả khối lượng sau khi tách. */
    public record Split(WorkoutType type, String volume) { }

    /**
     * Có loại bài rõ ràng thì giữ nguyên khối lượng. Không có thì tách tiền tố "MÃ | " của client cũ; không có tiền tố hợp lệ
     * thì giữ khối lượng như gửi và loại bài null. Mô tả rỗng thành null.
     */
    public static Split split(WorkoutType explicit, String volume) {
        if (explicit != null) return new Split(explicit, blankToNull(volume));
        if (volume == null) return new Split(null, null);
        Matcher m = LEGACY.matcher(volume);
        if (!m.matches()) return new Split(null, blankToNull(volume));
        return new Split(WorkoutType.valueOf(m.group(1).toUpperCase()), blankToNull(m.group(2)));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
