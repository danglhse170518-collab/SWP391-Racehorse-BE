package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.response.PageResponse;
import com.rtms.service.DailyHealthCheckService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class DailyHealthCheckController {
    private final DailyHealthCheckService checks;

    @Operation(summary = "Ngựa Groom chăm hôm nay, các mục cần kiểm tra và phiếu đã ghi")
    @GetMapping("/api/groom/daily-health-checks")
    @PreAuthorize("hasRole('GROOM')")
    public List<DailyHealthCheckService.Today> today(@AuthenticationPrincipal AuthUser me) {
        return checks.today(me);
    }

    @Operation(summary = "Ghi phiếu sức khỏe trong ngày, tự báo sự cố nếu có bất thường")
    @PostMapping("/api/horses/{id}/daily-health-checks")
    @PreAuthorize("hasRole('GROOM')")
    @ResponseStatus(HttpStatus.CREATED)
    public DailyHealthCheckService.Entry submit(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                                @Valid @RequestBody DailyHealthCheckService.Form form) {
        return checks.submit(id, form, me);
    }

    @Operation(summary = "Groom đang chăm và bác sĩ phụ trách xem lịch sử sức khỏe từng ngày")
    @GetMapping("/api/horses/{id}/daily-health-checks")
    @PreAuthorize("hasAnyRole('GROOM','VETERINARIAN')")
    public PageResponse<DailyHealthCheckService.Entry> history(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return checks.history(id, me, page, size);
    }
}
