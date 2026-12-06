package com.rtms.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** Các con số của Flow 05 trong system_settings (BR-34), có giá trị mặc định theo SRS. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RaceSettings {

    private final JdbcTemplate jdbc;

    /** Số giờ chủ ngựa được duyệt lượt đăng ký (BR-29). */
    public int ownerApprovalHours() {
        return Math.max(1, intValue("race.owner_approval_hours", 48));
    }

    /** Số ngày quá hạn hoá đơn thì chặn đăng ký đua (BR-50). */
    public int blockAfterOverdueDays() {
        return intValue("invoice.block_after_overdue_days", 30);
    }

    private int intValue(String key, int fallback) {
        try {
            List<String> rows = jdbc.queryForList(
                    "select setting_value from system_settings where setting_key = ?", String.class, key);
            return rows.isEmpty() ? fallback : Integer.parseInt(rows.get(0).trim());
        } catch (DataAccessException | NumberFormatException e) {
            log.warn("Setting {} unreadable, using {}", key, fallback);
            return fallback;
        }
    }
}
