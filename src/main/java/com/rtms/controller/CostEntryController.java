package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.HorseCostResponse;
import com.rtms.service.CostEntryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;

@Tag(name = "Flow 04 - Chi phí của ngựa")
@RestController
@RequiredArgsConstructor
public class CostEntryController {

    private final CostEntryService costEntryService;

    @Operation(summary = "Chi phí một tháng của ngựa (month=yyyy-MM, mặc định tháng này)")
    @GetMapping("/api/horses/{horseId}/costs")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public HorseCostResponse costs(@PathVariable Long horseId,
                                   @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                   @AuthenticationPrincipal AuthUser user) {
        return costEntryService.monthly(horseId, month == null ? YearMonth.now() : month, user);
    }
}
