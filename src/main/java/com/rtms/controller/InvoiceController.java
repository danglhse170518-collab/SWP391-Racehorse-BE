package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AdjustmentRequest;
import com.rtms.dto.request.RecordPaymentRequest;
import com.rtms.dto.response.InvoiceResponse;
import com.rtms.entity.enums.InvoiceStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;

@Tag(name = "Flow 06 - Hoá đơn và thanh toán")
@RestController
@RequestMapping("/api/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService service;

    @Operation(summary = "Club Manager: danh sách hoá đơn (lọc trạng thái, kỳ yyyy-MM)")
    @GetMapping
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PageResponse<InvoiceResponse> search(@RequestParam(required = false) InvoiceStatus status,
                                                @RequestParam(required = false) String period,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.search(status, period, page, size);
    }

    @Operation(summary = "Chủ ngựa: hoá đơn đã phát hành của tôi")
    @GetMapping("/my")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public List<InvoiceResponse> mine(@AuthenticationPrincipal AuthUser user) {
        return service.mine(user);
    }

    @Operation(summary = "Chi tiết hoá đơn: các dòng theo ngựa và các lần trả tiền")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER')")
    public InvoiceResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.get(id, user);
    }

    @Operation(summary = "Tạo hoá đơn nháp của một tháng (job tự chạy 06:00 ngày 1); chạy lại không tạo trùng")
    @PostMapping("/generate")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public InvoiceService.Generation generate(@RequestParam String month) {
        return service.generate(YearMonth.parse(month));
    }

    @Operation(summary = "Thêm dòng điều chỉnh vào hoá đơn nháp (số âm = giảm trừ), bắt buộc lý do")
    @PostMapping("/{id}/adjustments")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public InvoiceResponse adjust(@PathVariable Long id, @Valid @RequestBody AdjustmentRequest request,
                                  @AuthenticationPrincipal AuthUser user) {
        return service.addAdjustment(id, request.amount(), request.reason(), user);
    }

    @Operation(summary = "Phát hành hoá đơn cho chủ ngựa (hạn trả = hôm nay + invoice.due_days)")
    @PostMapping("/{id}/issue")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public InvoiceResponse issue(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.issue(id, user);
    }

    @Operation(summary = "Ghi nhận tiền chủ ngựa trả (CASH / TRANSFER)")
    @PostMapping("/{id}/payments")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public InvoiceResponse pay(@PathVariable Long id, @Valid @RequestBody RecordPaymentRequest request,
                               @AuthenticationPrincipal AuthUser user) {
        return service.recordPayment(id, request.amount(), request.method(), request.reference(), user);
    }
}
