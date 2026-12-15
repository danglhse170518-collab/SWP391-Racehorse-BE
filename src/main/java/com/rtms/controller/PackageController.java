package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ChangePackageRequest;
import com.rtms.service.PackageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.Map;

@Tag(name = "Gói dịch vụ")
@RestController
@RequiredArgsConstructor
public class PackageController {

    private final PackageService service;

    @Operation(summary = "Club Manager đổi gói của ngựa: BASIC (tối đa 3 buổi/tuần, không đua) hoặc ADVANCED")
    @PutMapping("/api/horses/{id}/service-package")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public Map<String, Object> change(@PathVariable Long id, @Valid @RequestBody ChangePackageRequest request,
                                      @AuthenticationPrincipal AuthUser user) {
        var horse = service.change(id, request.servicePackage(), user);
        return Map.of("horseId", horse.getId(), "servicePackage", horse.effectivePackage().name(),
                "label", horse.effectivePackage().label());
    }

    @Operation(summary = "Ghi phí gói của một tháng cho mọi ngựa (job tự chạy 05:45 ngày 1); chạy lại không ghi trùng")
    @PostMapping("/api/package-fees/charge")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PackageService.Charge charge(@RequestParam String month) {
        return service.charge(YearMonth.parse(month));
    }
}
