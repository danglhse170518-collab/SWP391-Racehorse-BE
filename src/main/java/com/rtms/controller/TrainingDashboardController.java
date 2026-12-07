package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.HorseFitnessResponse;
import com.rtms.dto.response.TrainingDashboardResponse;
import com.rtms.service.TrainingDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 02 - Tổng quan huấn luyện")
@RestController
@RequiredArgsConstructor
public class TrainingDashboardController {

    private final TrainingDashboardService dashboardService;

    @Operation(summary = "Tổng quan huấn luyện hôm nay: lịch tập, cảnh báo chưa xử lý, ngựa bị khoá/chấn thương")
    @GetMapping("/api/training/dashboard")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public TrainingDashboardResponse dashboard(@AuthenticationPrincipal AuthUser user) {
        return dashboardService.dashboard(user);
    }

    @Operation(summary = "Thể trạng huấn luyện của ngựa: 10 buổi đã tập gần nhất kèm chỉ số và điểm đánh giá")
    @GetMapping("/api/horses/{id}/fitness")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER','GROOM','HORSE_OWNER')")
    public HorseFitnessResponse fitness(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return dashboardService.fitness(id, user);
    }
}
