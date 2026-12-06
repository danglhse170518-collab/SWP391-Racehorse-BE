package com.rtms.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** TrainingSettings: giá trị mặc định theo SRS khi chưa có bảng/khoá, và đọc đúng giá trị khi có. */
class TrainingSettingsTest extends TrainingTestBase {

    @Autowired TrainingSettings settings;

    @Test
    void defaultsApplyWhenSystemSettingsTableIsMissing() {
        // Trong test H2 chưa có entity SystemSetting nên bảng không tồn tại.
        assertThat(settings.maxHeartRateBpm()).isEqualTo(220);
        assertThat(settings.maxTemperatureC()).isEqualByComparingTo("38.5");
        assertThat(settings.missingPlanDays()).isEqualTo(3);
        assertThat(settings.renewReminderDays()).isEqualTo(3);
        assertThat(settings.missedAlertCount()).isEqualTo(2);
        assertThat(settings.maxWeeklyIncreasePct()).isEqualTo(20);
        assertThat(settings.minAgeHeavyYears()).isEqualTo(2);
        assertThat(settings.lowRatingAvg()).isEqualByComparingTo("2.5");
    }

    @Test
    void storedValuesOverrideTheDefaults() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("alert.max_heart_rate_bpm"))).thenReturn(List.of("200"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq("alert.max_temperature_c"))).thenReturn(List.of(" 39.0 "));
        when(jdbc.queryForList(anyString(), eq(String.class), eq("plan.low_rating_avg"))).thenReturn(List.of("3"));
        TrainingSettings custom = new TrainingSettings(jdbc);

        assertThat(custom.maxHeartRateBpm()).isEqualTo(200);
        assertThat(custom.maxTemperatureC()).isEqualByComparingTo("39.0");
        assertThat(custom.lowRatingAvg()).isEqualByComparingTo("3");
        assertThat(custom.missingPlanDays()).isEqualTo(3); // khoá khác vẫn mặc định
    }

    @Test
    void invalidStoredValueFallsBackToTheDefault() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("alert.max_heart_rate_bpm"))).thenReturn(List.of("abc"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq("alert.max_temperature_c"))).thenReturn(List.of("hot"));
        TrainingSettings custom = new TrainingSettings(jdbc);

        assertThat(custom.maxHeartRateBpm()).isEqualTo(220);
        assertThat(custom.maxTemperatureC()).isEqualByComparingTo(new BigDecimal("38.5"));
    }

    @Test
    void databaseErrorFallsBackToTheDefault() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), anyString())).thenThrow(new DataAccessResourceFailureException("down"));
        assertThat(new TrainingSettings(jdbc).maxWeeklyIncreasePct()).isEqualTo(20);
    }

    @Test
    void nonsensicalSmallValuesAreClamped() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("plan.missing_alert_days"))).thenReturn(List.of("0"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq("load.max_weekly_increase_pct"))).thenReturn(List.of("-5"));
        TrainingSettings custom = new TrainingSettings(jdbc);

        assertThat(custom.missingPlanDays()).isEqualTo(1);
        assertThat(custom.maxWeeklyIncreasePct()).isZero();
    }
}
