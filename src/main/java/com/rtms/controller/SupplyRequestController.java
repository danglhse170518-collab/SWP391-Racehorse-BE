package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.SubmitSupplyRequest;
import com.rtms.dto.response.SupplyRequestResponse;
import com.rtms.entity.enums.SupplyRequestStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.SupplyRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 04 - Phiếu yêu cầu vật tư")
@RestController
@RequestMapping("/api/supply-requests")
@RequiredArgsConstructor
public class SupplyRequestController {

    private final SupplyRequestService supplyRequestService;

    @Operation(summary = "Groom yêu cầu vật tư cho khu mình; Vet yêu cầu thuốc cho kho thuốc")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('GROOM','VETERINARIAN')")
    public SupplyRequestResponse submit(@Valid @RequestBody SubmitSupplyRequest request,
                                        @AuthenticationPrincipal AuthUser user) {
        return supplyRequestService.submit(request, user);
    }

    @Operation(summary = "Danh sách phiếu (Club Manager thấy tất cả, người khác thấy phiếu của mình)")
    @GetMapping
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','GROOM','VETERINARIAN')")
    public PageResponse<SupplyRequestResponse> list(@RequestParam(required = false) SupplyRequestStatus status,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size,
                                                    @AuthenticationPrincipal AuthUser user) {
        return supplyRequestService.list(status, page, size, user);
    }

    @Operation(summary = "Club Manager duyệt phiếu")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyRequestResponse approve(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return supplyRequestService.approve(id, user);
    }

    @Operation(summary = "Club Manager từ chối phiếu kèm lý do")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyRequestResponse reject(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                        @AuthenticationPrincipal AuthUser user) {
        return supplyRequestService.reject(id, request.reason(), user);
    }

    @Operation(summary = "Club Manager xác nhận đã nhận hàng – cộng kho")
    @PostMapping("/{id}/receive")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public SupplyRequestResponse receive(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return supplyRequestService.receive(id, user);
    }
}
