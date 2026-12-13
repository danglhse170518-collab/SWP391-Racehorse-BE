package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.dto.response.RoutineExamScheduleResponse;
import com.rtms.service.RoutineExamScheduleService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/routine-exams")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('VETERINARIAN')")
public class RoutineExamScheduleController {
    private final RoutineExamScheduleService schedule;

    @GetMapping("/schedule")
    public RoutineExamScheduleResponse schedule(@AuthenticationPrincipal AuthUser me) {
        return schedule.currentWeek(me);
    }

    @GetMapping("/reminders")
    public List<NotificationResponse> reminders(@AuthenticationPrincipal AuthUser me) {
        return schedule.reminders(me);
    }
}
