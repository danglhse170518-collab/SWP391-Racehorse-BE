package com.rtms.service;

import com.rtms.config.ClockConfig;
import com.rtms.exception.ApiException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HorseAdmissionAgeTest {
    @ParameterizedTest
    @CsvSource({
            "2024-06-15, 2025-12-15",
            "2023-08-31, 2025-02-28",
            "2022-08-31, 2024-02-29",
            "2024-02-29, 2025-08-29"
    })
    void eligibleAtVietnamMidnightExactlyEighteenMonthsLater(LocalDate birthDate, LocalDate eligibleOn) {
        var midnight = eligibleOn.atStartOfDay(ClockConfig.VIETNAM).toInstant();
        var before = new HorseAdmissionAge(Clock.fixed(midnight.minusSeconds(1), ClockConfig.VIETNAM));
        var onDate = new HorseAdmissionAge(Clock.fixed(midnight, ClockConfig.VIETNAM));
        assertThatThrownBy(() -> before.requireEligible(birthDate))
                .isInstanceOf(ApiException.class).hasMessageContaining("18 tháng");
        onDate.requireEligible(birthDate);
    }
}
