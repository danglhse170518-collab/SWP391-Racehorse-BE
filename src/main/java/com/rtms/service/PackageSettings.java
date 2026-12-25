package com.rtms.service;

import com.rtms.entity.enums.ServicePackage;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Giá gói mỗi tháng, giới hạn buổi tập của Gói cơ bản và hạn thanh toán tháng đầu (system_settings, có mặc định).
 * Club Manager chỉnh qua PUT /api/packages/settings.
 */
@Component
@RequiredArgsConstructor
public class PackageSettings {

    static final String BASIC_FEE = "fee.package.basic_monthly_vnd";
    static final String ADVANCED_FEE = "fee.package.advanced_monthly_vnd";
    static final String BASIC_SESSIONS = "package.basic.max_sessions_per_week";
    static final String PAYMENT_DUE_DAYS = "package.payment_due_days";
    static final String BASIC_RACES = "package.basic.max_races_per_month";
    static final String BASIC_EXAM_GAP = "package.basic.routine_exam_gap_days";

    private final JdbcTemplate jdbc;

    public BigDecimal monthlyFee(ServicePackage p) {
        return p == ServicePackage.BASIC ? new BigDecimal(value(BASIC_FEE, 12_000))
                : new BigDecimal(value(ADVANCED_FEE, 20_000));
    }

    public int basicMaxSessionsPerWeek() {
        return value(BASIC_SESSIONS, 3);
    }

    /** Số giải đua tối đa mỗi tháng của ngựa gói cơ bản (gói nâng cao không giới hạn). */
    public int basicMaxRacesPerMonth() {
        return Math.max(1, value(BASIC_RACES, 1));
    }

    /** Gói cơ bản khám định kỳ cách nhau ít nhất N ngày (mặc định 28, khoảng 1 lần/tháng); gói nâng cao khám mọi đợt của khu. */
    public int basicRoutineExamGapDays() {
        return Math.max(1, value(BASIC_EXAM_GAP, 28));
    }

    /** Số ngày chủ ngựa có để chọn gói và thanh toán tháng đầu, tính từ ngày ngựa được nhận. */
    public int paymentDueDays() {
        return Math.max(1, value(PAYMENT_DUE_DAYS, 3));
    }

    public int invoiceDueDays() {
        return Math.max(1, value("invoice.due_days", 15));
    }

    void save(String key, int value, String description) {
        int n = jdbc.update("update system_settings set setting_value = ? where setting_key = ?", String.valueOf(value), key);
        if (n == 0) {
            jdbc.update("insert into system_settings (setting_key, setting_value, description) values (?, ?, ?)",
                    key, String.valueOf(value), description);
        }
    }

    private int value(String key, int fallback) {
        try {
            List<String> rows = jdbc.queryForList(
                    "select setting_value from system_settings where setting_key = ?", String.class, key);
            return rows.isEmpty() ? fallback : Math.max(0, Integer.parseInt(rows.get(0).trim()));
        } catch (DataAccessException | NumberFormatException e) {
            return fallback;
        }
    }
}
