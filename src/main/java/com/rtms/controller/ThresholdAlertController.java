package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.ThresholdAlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 02 - Chỉ số sinh tồn và cảnh báo")
@RestController
@RequiredArgsConstructor
public class ThresholdAlertController {

    private final ThresholdAlertService alertService;

    @Operation(summary = "Danh sách cảnh báo chỉ số vượt ngưỡng (chưa xử lý lên đầu; lọc theo ngựa, đã/chưa xử lý)")
    @GetMapping("/api/threshold-alerts")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public PageResponse<ThresholdAlertResponse> list(@RequestParam(required = false) Long horseId,
                                                     @RequestParam(required = false) Boolean handled,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size,
                                                     @AuthenticationPrincipal AuthUser user) {
        return alertService.list(horseId, handled, page, size, user);
    }

    @Operation(summary = "Đánh dấu cảnh báo đã xử lý (chỉ bác sĩ thú y, một lần)")
    @PutMapping("/api/threshold-alerts/{id}/handle")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public ThresholdAlertResponse handle(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return alertService.handle(id, user);
    }
}
