package com.rtms.service;

import com.rtms.exception.ApiException;
import jakarta.validation.constraints.*;
import org.springframework.transaction.annotation.Transactional;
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

    public record Medical(@Min(1) @Max(3650) Integer vaccinationDays,
                          @Min(1) @Max(3650) Integer dewormingDays,
                          @Min(1) @Max(3650) Integer farrierDays,
                          @NotNull @Min(0) @Max(3650) Integer vaccinationRestDays,
                          @NotNull @Min(0) @Max(3650) Integer vaccinationMonitoringDays,
                          @NotNull @Min(1) @Max(3650) Integer reminderFirstDays,
                          @NotNull @Min(0) @Max(3649) Integer reminderLastDays) {}

    private Integer days(String key) {
        int value = intValue(key, 0);
        return value > 0 ? value : null;
    }

    @Transactional(readOnly = true)
    public Medical medical() {
        return new Medical(days("care.vaccination_days"), days("care.deworming_days"), days("care.farrier_days"),
                intValue("care.vaccination_rest_days", 0), intValue("care.vaccination_monitoring_days", 0),
                intValue("care.reminder_first_days", 7), intValue("care.reminder_last_days", 1));
    }

    @Transactional
    public Medical saveMedical(Medical m) {
        if (m.reminderFirstDays() <= m.reminderLastDays()) {
            throw ApiException.badRequest("Số ngày nhắc lần đầu phải lớn hơn lần cuối.");
        }
        put("care.vaccination_days", m.vaccinationDays());
        put("care.deworming_days", m.dewormingDays());
        put("care.farrier_days", m.farrierDays());
        put("care.vaccination_rest_days", m.vaccinationRestDays());
        put("care.vaccination_monitoring_days", m.vaccinationMonitoringDays());
        put("care.reminder_first_days", m.reminderFirstDays());
        put("care.reminder_last_days", m.reminderLastDays());
        return m;
    }

    private void put(String key, Integer value) {
        if (value == null) {
            jdbc.update("delete from system_settings where setting_key = ?", key);
        } else {
            jdbc.update("""
                    insert into system_settings (setting_key, setting_value, description) values (?, ?, ?)
                    on duplicate key update setting_value = ?
                    """, key, value.toString(), key, value.toString());
        }
    }

    public LocalDate nextPreventiveDate(PreventiveCare.Type type, LocalDate from) {
        Integer override = days("care." + type.name().toLowerCase(java.util.Locale.ROOT) + "_days");
        if (override != null) return from.plusDays(override);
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
