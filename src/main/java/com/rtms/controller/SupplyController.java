package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.DirectPurchaseRequest;
import com.rtms.dto.request.RecordLossRequest;
import com.rtms.dto.request.SaveSupplyRequest;
import com.rtms.dto.response.SupplyResponse;
import com.rtms.dto.response.SupplyStockResponse;
import com.rtms.dto.response.SupplyTransactionResponse;
import com.rtms.entity.enums.SupplyCategory;
import com.rtms.response.PageResponse;
import com.rtms.service.SupplyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 04 - Vật tư & tồn kho")
@RestController
@RequestMapping("/api/supplies")
@RequiredArgsConstructor
public class SupplyController {

    private final SupplyService supplyService;
    private final com.rtms.service.SharedSupplyService sharedSupplyService;

    @Operation(summary = "Danh mục thức ăn, thuốc, dụng cụ")
    @GetMapping
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','GROOM')")
    public List<SupplyResponse> search(@RequestParam(required = false) SupplyCategory category,
                                       @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "true") boolean activeOnly) {
        return supplyService.search(category, q, activeOnly);
    }

    @Operation(summary = "Club Manager thêm vật tư vào danh mục")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyResponse create(@Valid @RequestBody SaveSupplyRequest request) {
        return supplyService.create(request);
    }

    @Operation(summary = "Club Manager sửa vật tư (đơn giá, mức tối thiểu, ngừng dùng)")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyResponse update(@PathVariable Integer id, @Valid @RequestBody SaveSupplyRequest request) {
        return supplyService.update(id, request);
    }

    @Operation(summary = "Tồn kho theo khu, món sắp hết lên đầu (Groom chỉ thấy khu mình)")
    @GetMapping("/stocks")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','GROOM')")
    public List<SupplyStockResponse> stocks(@RequestParam(required = false) Integer areaId,
                                            @AuthenticationPrincipal AuthUser user) {
        return supplyService.stocks(areaId, user);
    }

    @Operation(summary = "Lịch sử biến động kho")
    @GetMapping("/transactions")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PageResponse<SupplyTransactionResponse> transactions(@RequestParam(required = false) Integer areaId,
                                                                @RequestParam(required = false) Integer supplyId,
                                                                @RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size) {
        return supplyService.transactions(areaId, supplyId, page, size);
    }

    @Operation(summary = "Club Manager nhập kho do mua trực tiếp")
    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyTransactionResponse purchase(@Valid @RequestBody DirectPurchaseRequest request,
                                              @AuthenticationPrincipal AuthUser user) {
        return supplyService.purchase(request, user);
    }

    @Operation(summary = "Club Manager ghi hao hụt (hư hỏng) – không tính cho chủ ngựa")
    @PostMapping("/losses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyTransactionResponse loss(@Valid @RequestBody RecordLossRequest request,
                                          @AuthenticationPrincipal AuthUser user) {
        return supplyService.recordLoss(request, user);
    }

    @io.swagger.v3.oas.annotations.Operation(summary = "Ghi vật tư dùng chung cho cả khu (chất độn, sát trùng, dụng cụ) - BR-42; Groom chỉ khu mình")
    @PostMapping("/shared-usage")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','GROOM')")
    public SupplyTransactionResponse sharedUse(@Valid @RequestBody com.rtms.dto.request.RecordSharedUseRequest request,
                                               @AuthenticationPrincipal AuthUser user) {
        return sharedSupplyService.recordUse(request, user);
    }

    @io.swagger.v3.oas.annotations.Operation(summary = "Chia chi phí vật tư dùng chung của một tháng cho các ngựa trong khu (job tự chạy 05:30 ngày 1); chạy lại không ghi trùng")
    @PostMapping("/shared-usage/allocate")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public com.rtms.service.SharedSupplyService.Allocation allocate(@RequestParam String month) {
        return sharedSupplyService.allocate(java.time.YearMonth.parse(month));
    }
}
