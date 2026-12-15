package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.WeeklyReportResponse;
import com.rtms.service.WeeklyReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(name = "Gói dịch vụ")
@RestController
@RequiredArgsConstructor
public class WeeklyReportController {

    private final WeeklyReportService service;

    @Operation(summary = "Báo cáo tuần của ngựa (thứ Hai - Chủ nhật chứa weekOf, mặc định tuần này): buổi tập, cự ly, điểm, "
            + "sinh hiệu, cảnh báo, cân nặng. Chủ ngựa chỉ xem được khi ngựa dùng gói nâng cao")
    @GetMapping("/api/horses/{id}/weekly-report")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public WeeklyReportResponse report(@PathVariable Long id,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekOf,
                                       @AuthenticationPrincipal AuthUser user) {
        return service.report(id, weekOf, user);
    }
}
