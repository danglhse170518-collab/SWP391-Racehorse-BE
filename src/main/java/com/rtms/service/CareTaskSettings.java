package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.rtms.entity.PreventiveCare;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Đọc các con số của Flow 03 và 04 từ bảng system_settings (BR-34). Khi bảng hoặc khoá chưa có thì dùng giá trị
 * mặc định theo SRS, để chức năng vẫn chạy trước khi module SystemSetting hoàn thành.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CareTaskSettings {

    private final JdbcTemplate jdbc;

    public LocalDate nextPreventiveDate(PreventiveCare.Type type, LocalDate from) {
        return switch (type) {
            case VACCINATION -> from.plusMonths(Math.max(1, intValue("care.vaccination_months", 6)));
            case DEWORMING -> from.plusMonths(Math.max(1, intValue("care.deworming_months", 3)));
            case FARRIER -> from.plusWeeks(Math.max(1, intValue("care.farrier_weeks", 6)));
        };
    }

    public int overdueMinutes() {
        return intValue("care.overdue_minutes", 60);
    }

    public int lowIntakePct() {
        return intValue("care.low_intake_pct", 70);
    }

    public int lowIntakeMeals() {
        return Math.max(1, intValue("care.low_intake_meals", 2));
    }

    public int varianceReasonPct() {
        return intValue("feeding.variance_reason_pct", 10);
    }

    public int lossAlertPct() {
        return intValue("stock.loss_alert_pct", 3);
    }

    public LocalTime mealTime(com.rtms.entity.enums.Meal meal) {
        return switch (meal) {
            case MORNING -> timeValue("care.time.morning", LocalTime.of(6, 0));
            case NOON -> timeValue("care.time.noon", LocalTime.of(11, 30));
            case EVENING -> timeValue("care.time.evening", LocalTime.of(17, 30));
        };
    }

    public LocalTime cleaningTime() {
        return timeValue("care.time.cleaning", LocalTime.of(8, 0));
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

    private LocalTime timeValue(String key, LocalTime fallback) {
        String v = read(key);
        try {
            return v == null ? fallback : LocalTime.parse(v.trim());
        } catch (RuntimeException e) {
            log.warn("Setting {} = '{}' is not a time (HH:mm), using {}", key, v, fallback);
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
