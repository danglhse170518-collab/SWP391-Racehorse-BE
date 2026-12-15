package com.rtms.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.PackageFeeResponse;
import com.rtms.dto.response.PackagePaymentResponse;
import com.rtms.service.PackagePaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

@Tag(name = "Thanh toán phí gói qua PayOS")
@RestController
@RequestMapping("/api/package-payments")
@RequiredArgsConstructor
public class PackagePaymentController {

    private final PackagePaymentService service;

    @Operation(summary = "Chủ ngựa: các khoản phí gói tháng của tôi và tình trạng thanh toán")
    @GetMapping("/my")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public List<PackageFeeResponse> mine(@AuthenticationPrincipal AuthUser user) {
        return service.myFees(user);
    }

    @Operation(summary = "Club Manager: phí gói của một tháng (yyyy-MM) và ai đã trả")
    @GetMapping
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<PackageFeeResponse> month(@RequestParam String month) {
        return service.feesOfMonth(YearMonth.parse(month));
    }

    @Operation(summary = "Chủ ngựa: tạo mã QR PayOS cho một khoản phí gói (còn hạn thì trả lại mã cũ)")
    @PostMapping("/fees/{costEntryId}")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public PackagePaymentResponse pay(@PathVariable Long costEntryId, @AuthenticationPrincipal AuthUser user) {
        return service.pay(costEntryId, user);
    }

    @Operation(summary = "Kiểm tra lại trạng thái lệnh với PayOS")
    @PostMapping("/{orderCode}/sync")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public PackagePaymentResponse sync(@PathVariable Long orderCode, @AuthenticationPrincipal AuthUser user) {
        return service.sync(orderCode, user);
    }

    @Operation(summary = "Webhook PayOS (không cần đăng nhập, kiểm tra bằng chữ ký)")
    @PostMapping("/payos/webhook")
    public Map<String, Object> webhook(@RequestBody JsonNode body) {
        service.webhook(body);
        return Map.of("success", true);
    }
}
