package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/** Giới hạn nhân viên (BR-57) và thời hạn hàng chờ (BR-56) trong system_settings, có giá trị mặc định theo SRS. */
@Component
@RequiredArgsConstructor
public class AdmissionSettings {

    private final JdbcTemplate jdbc;

    public int groomMaxHorses() {
        return intValue("groom.max_horses", 8);
    }

    public int trainerMaxHorses() {
        return intValue("trainer.max_horses", 20);
    }

    public int vetMaxHorses() {
        return intValue("vet.max_horses", 40);
    }

    public int queueConfirmAfterDays() {
        return intValue("queue.confirm_after_days", 60);
    }

    public int queueAutoCancelDays() {
        return intValue("queue.auto_cancel_days", 7);
    }

    private int intValue(String key, int fallback) {
        try {
            List<String> rows = jdbc.queryForList(
                    "select setting_value from system_settings where setting_key = ?", String.class, key);
            return rows.isEmpty() ? fallback : Math.max(1, Integer.parseInt(rows.get(0).trim()));
        } catch (DataAccessException | NumberFormatException e) {
            return fallback;
        }
    }
}
