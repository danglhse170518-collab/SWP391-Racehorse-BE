package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Đọc các con số của Flow 02 từ bảng system_settings (BR-17, BR-60, BR-62...). Khi bảng hoặc khoá chưa có
 * thì dùng giá trị mặc định theo SRS, cùng cách làm với CareTaskSettings.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrainingSettings {

    private final JdbcTemplate jdbc;

    /** BR-17: nhịp tim vượt mức này thì cảnh báo (bpm). */
    public int maxHeartRateBpm() {
        return intValue("alert.max_heart_rate_bpm", 220);
    }

    /** BR-17: thân nhiệt vượt mức này thì cảnh báo (°C). */
    public BigDecimal maxTemperatureC() {
        return decimalValue("alert.max_temperature_c", new BigDecimal("38.5"));
    }

    /** BR-60: số ngày ngựa Đủ điều kiện được phép không có giáo án. */
    public int missingPlanDays() {
        return Math.max(1, intValue("plan.missing_alert_days", 3));
    }

    /** BR-60: nhắc gia hạn trước khi giáo án hết bao nhiêu ngày. */
    public int renewReminderDays() {
        return Math.max(0, intValue("plan.renew_reminder_days", 3));
    }

    /** BR-60: số buổi Bỏ lỡ liên tiếp thì nhắc Head Trainer lên lịch lại. */
    public int missedAlertCount() {
        return Math.max(1, intValue("session.missed_alert_count", 2));
    }

    /** BR-15: tuần này được tăng tối đa bao nhiêu % cự ly so với tuần trước. */
    public int maxWeeklyIncreasePct() {
        return Math.max(0, intValue("load.max_weekly_increase_pct", 20));
    }

    /** BR-15: tuổi tối thiểu để tập buổi Nặng. */
    public int minAgeHeavyYears() {
        return Math.max(0, intValue("training.min_age_heavy_years", 2));
    }

    /** Cho bắt đầu buổi tập sớm hơn giờ vào ca tối đa bao nhiêu phút. */
    public int startEarlyMinutes() {
        return Math.max(0, intValue("training.start_early_minutes", 30));
    }

    /** Số ngựa tối đa trong một ca của một ngày (một Head Trainer giữ ca). */
    public int maxHorsesPerShift() {
        return Math.max(1, intValue("training.max_horses_per_shift", 3));
    }

    /** BR-62: điểm đánh giá trung bình (3 buổi gần nhất) bằng hoặc thấp hơn mức này thì đề xuất hạ phase. */
    public BigDecimal lowRatingAvg() {
        return decimalValue("plan.low_rating_avg", new BigDecimal("2.5"));
    }

    private int intValue(String key, int fallback) {
        String v = read(key);
        try {
            return v == null ? fallback : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Setting {} = '{}' is not a number, using {}", key, v, fallback);
            return fallback;
        }
    }

    private BigDecimal decimalValue(String key, BigDecimal fallback) {
        String v = read(key);
        try {
            return v == null ? fallback : new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Setting {} = '{}' is not a number, using {}", key, v, fallback);
            return fallback;
        }
    }

    private String read(String key) {
        try {
            List<String> rows = jdbc.queryForList(
                    "select setting_value from system_settings where setting_key = ?", String.class, key);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (DataAccessException e) {
            return null;
        }
    }
}
