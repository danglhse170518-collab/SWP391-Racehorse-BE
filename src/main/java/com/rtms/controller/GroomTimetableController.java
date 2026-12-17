package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.service.GroomTimetableService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
public class GroomTimetableController {
    private final GroomTimetableService timetable;

    @GetMapping("/api/groom-shifts/timetable")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','GROOM')")
    public GroomTimetableService.Week week(@RequestParam LocalDate weekOf,
            @RequestParam(required = false) Long groomId, @AuthenticationPrincipal AuthUser actor) {
        return timetable.week(weekOf, groomId, actor);
    }
}
