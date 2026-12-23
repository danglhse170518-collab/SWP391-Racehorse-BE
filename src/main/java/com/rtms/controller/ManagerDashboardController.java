package com.rtms.controller;

import com.rtms.service.ManagerDashboardService;
import com.rtms.service.ManagerDashboardService.Admission;
import com.rtms.service.ManagerDashboardService.Totals;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/manager/dashboard")
@PreAuthorize("hasRole('CLUB_MANAGER')")
@RequiredArgsConstructor
public class ManagerDashboardController {
    private final ManagerDashboardService dashboard;

    @GetMapping("/totals")
    public Totals totals() {
        return dashboard.totals();
    }

    @GetMapping("/stalls")
    public Map<String, Long> stalls() {
        return dashboard.stalls();
    }

    @GetMapping("/admissions")
    public List<Admission> admissions() {
        return dashboard.admissions();
    }
}
