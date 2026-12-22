package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordDepartureRequest;
import com.rtms.dto.request.RequestHorseWithdrawal;
import com.rtms.dto.response.HorseWithdrawalResponse;
import com.rtms.entity.HorseWithdrawal;
import com.rtms.response.PageResponse;
import com.rtms.service.HorseWithdrawalService;
import com.rtms.dto.response.HorseDepartureResponse;
import com.rtms.service.HorseDepartureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Ngựa rời trung tâm")
@RestController
@RequiredArgsConstructor
public class HorseDepartureController {

    private final HorseDepartureService service;
    private final HorseWithdrawalService withdrawals;

    @Operation(summary = "Chủ ngựa báo trước ít nhất 30 ngày để rút ngựa khỏi CLB")
    @PostMapping("/api/horses/{id}/withdrawal-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public HorseWithdrawalResponse requestWithdrawal(@PathVariable Long id,
                                                      @Valid @RequestBody(required = false) RequestHorseWithdrawal request,
                                                      @AuthenticationPrincipal AuthUser user) {
        return withdrawals.request(id, request, user);
    }

    @Operation(summary = "Xem yêu cầu rút ngựa của mình hoặc toàn CLB nếu là quản lý")
    @GetMapping("/api/horse-withdrawal-requests")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public PageResponse<HorseWithdrawalResponse> withdrawals(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) Long horseId, @RequestParam(required = false) HorseWithdrawal.Status status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return withdrawals.list(user, horseId, status, page, size);
    }

    @Operation(summary = "Chủ ngựa hủy yêu cầu rút trước khi bàn giao")
    @PostMapping("/api/horses/{id}/withdrawal-requests/{requestId}/cancel")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public HorseWithdrawalResponse cancelWithdrawal(@PathVariable Long id, @PathVariable Long requestId,
                                                     @AuthenticationPrincipal AuthUser user) {
        return withdrawals.cancel(id, requestId, user);
    }

    @Operation(summary = "Club Manager ghi ngựa rời trung tâm (BR-10): giải phóng ô chuồng, huỷ buổi tập, việc chăm sóc, "
            + "lượt đua sắp tới; đóng giáo án, khẩu phần, lịch phòng ngừa")
    @PostMapping("/api/horses/{id}/departure")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseDepartureResponse depart(@PathVariable Long id, @Valid @RequestBody RecordDepartureRequest request,
                                         @AuthenticationPrincipal AuthUser user) {
        return service.depart(id, request, user);
    }
}
