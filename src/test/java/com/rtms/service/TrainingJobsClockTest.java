package com.rtms.service;

import com.rtms.config.ClockConfig;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Job dùng ngày Việt Nam, không dùng ngày UTC của máy chủ. */
class TrainingJobsClockTest {

    /** 18:30 UTC ngày 1/6 là 01:30 ngày 2/6 giờ Việt Nam. */
    private final Clock clock = Clock.fixed(Instant.parse("2026-06-01T18:30:00Z"), ClockConfig.VIETNAM);

    @Test
    void markMissedUsesTheVietnamDate() {
        var sessions = mock(TrainingSessionService.class);
        new TrainingJobs(sessions, mock(TrainingCoverageService.class), mock(VitalSignService.class), clock).markMissed();
        verify(sessions).markMissed(LocalDate.of(2026, 6, 2));
    }

    @Test
    void catchUpMarksYesterdayInVietnam() {
        var sessions = mock(TrainingSessionService.class);
        new TrainingJobs(sessions, mock(TrainingCoverageService.class), mock(VitalSignService.class), clock).catchUp();
        verify(sessions).markMissed(LocalDate.of(2026, 6, 1));
    }
}
