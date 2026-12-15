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
    private final com.rtms.service.PackageDueService due;

    @Operation(summary = "Hai gói dịch vụ: giá mỗi tháng, quyền lợi (cả hai đều đăng ký đua) và hạn thanh toán tháng đầu")
    @GetMapping("/api/packages")
    public com.rtms.dto.response.PackageCatalogResponse catalog() {
        return service.catalog();
    }

    @Operation(summary = "Club Manager chỉnh giá gói, số buổi tập/tuần của Gói cơ bản và số ngày được thanh toán tháng đầu")
    @PutMapping("/api/packages/settings")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public com.rtms.dto.response.PackageCatalogResponse settings(
            @Valid @RequestBody com.rtms.dto.request.UpdatePackageSettingsRequest request, @AuthenticationPrincipal AuthUser user) {
        return service.updateSettings(request, user);
    }

    @Operation(summary = "Chủ ngựa: ngựa vừa được nhận đang chờ chọn gói và thanh toán tháng đầu, kèm hạn")
    @GetMapping("/api/packages/due")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public java.util.List<com.rtms.dto.response.PackageDueResponse> due(@AuthenticationPrincipal AuthUser user) {
        return due.due(user);
    }

    @Operation(summary = "Chủ ngựa chọn gói cho ngựa vừa được nhận và nhận QR PayOS thanh toán tháng đầu; quá hạn ngựa bị hủy khỏi CLB")
    @PostMapping("/api/packages/due/{horseId}")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public com.rtms.dto.response.PackagePaymentResponse choose(@PathVariable Long horseId,
            @Valid @RequestBody com.rtms.dto.request.ChooseAdmissionPackageRequest request, @AuthenticationPrincipal AuthUser user) {
        return due.choose(horseId, request.servicePackage(), user);
    }

    @Operation(summary = "Club Manager đổi gói của ngựa: BASIC (giới hạn buổi/tuần, chỉ Nhẹ/Vừa, giới hạn giải/tháng) hoặc ADVANCED; warnings: buổi Nặng đã xếp cần sửa khi hạ gói")
    @PutMapping("/api/horses/{id}/service-package")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public Map<String, Object> change(@PathVariable Long id, @Valid @RequestBody ChangePackageRequest request,
                                      @AuthenticationPrincipal AuthUser user) {
        var horse = service.change(id, request.servicePackage(), user);
        return Map.of("horseId", horse.getId(), "servicePackage", horse.effectivePackage().name(),
                "label", horse.effectivePackage().label(), "warnings", service.downgradeWarnings(horse));
    }

    @Operation(summary = "Ghi phí gói của một tháng cho mọi ngựa (job tự chạy 05:45 ngày 1); chạy lại không ghi trùng")
    @PostMapping("/api/package-fees/charge")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PackageService.Charge charge(@RequestParam String month) {
        return service.charge(YearMonth.parse(month));
    }
}
