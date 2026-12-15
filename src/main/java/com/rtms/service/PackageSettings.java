package com.rtms.service;

import com.rtms.entity.enums.ServicePackage;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/** Giá gói mỗi tháng và giới hạn buổi tập của Gói cơ bản (system_settings, có mặc định). */
@Component
@RequiredArgsConstructor
public class PackageSettings {

    private final JdbcTemplate jdbc;

    public BigDecimal monthlyFee(ServicePackage p) {
        return p == ServicePackage.BASIC ? new BigDecimal(value("fee.package.basic_monthly_vnd", 6_000_000))
                : new BigDecimal(value("fee.package.advanced_monthly_vnd", 10_000_000));
    }

    /** BR-48: số ngày trả tiền sau khi phát hành hoá đơn. */
    public int invoiceDueDays() {
        return value("invoice.due_days", 15);
    }

    public int basicMaxSessionsPerWeek() {
        return value("package.basic.max_sessions_per_week", 3);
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
