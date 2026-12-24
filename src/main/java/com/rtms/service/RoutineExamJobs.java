package com.rtms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static com.rtms.service.RoutineExamPlanningService.*;

@Component
@Profile("!shared-db")
@RequiredArgsConstructor
public class RoutineExamJobs {
    private final RoutineExamPlanningService planning;
    private final RoutineExamScheduleService schedule;

    @Scheduled(cron = "0 0 0 * * MON", zone = ZONE)
    public void generateMonday() {
        planning.generateWeek(today());
    }

    // Kiểm tra lại ca thay đổi trong ngày trước khám. Thông báo được chống trùng tại service.
    @Scheduled(cron = "0 */5 * * * *", zone = ZONE)
    public void remindTomorrow() {
        schedule.sendDueReminders(today());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void catchUp() {
        generateMonday();
        remindTomorrow();
    }
}
