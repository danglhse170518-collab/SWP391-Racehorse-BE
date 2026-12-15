package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ApproveGroomLeaveRequest;
import com.rtms.dto.request.CreateGroomLeaveRequest;
import com.rtms.dto.request.GroomReturnRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.response.GroomLeaveResponse;
import com.rtms.entity.enums.GroomLeaveStatus;
import com.rtms.service.GroomLeaveService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 04 - Groom nghỉ và trực thay")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/groom-leaves")
public class GroomLeaveController {
    private final GroomLeaveService service;

    @Operation(summary = "Groom báo nghỉ (để trống ngày kết thúc khi chưa biết ngày quay lại); Manager được thông báo")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('GROOM')")
    public GroomLeaveResponse request(@Valid @RequestBody CreateGroomLeaveRequest request,
                                      @AuthenticationPrincipal AuthUser user) {
        return service.request(request, user);
    }

    @Operation(summary = "Groom xem các yêu cầu nghỉ của mình")
    @GetMapping("/my")
    @PreAuthorize("hasRole('GROOM')")
    public List<GroomLeaveResponse> mine(@AuthenticationPrincipal AuthUser user) {
        return service.mine(user);
    }

    @Operation(summary = "Manager xem yêu cầu nghỉ, lọc theo trạng thái")
    @GetMapping
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<GroomLeaveResponse> list(@RequestParam(required = false) GroomLeaveStatus status) {
        return service.list(status);
    }

    @Operation(summary = "Chi tiết yêu cầu; Manager nhận kèm ngựa cần trực thay (horses) và Groom có thể nhận (candidates)")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','GROOM')")
    public GroomLeaveResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.get(id, user);
    }

    @Operation(summary = "Groom hủy yêu cầu đang chờ duyệt")
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('GROOM')")
    public GroomLeaveResponse cancel(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.cancel(id, user);
    }

    @Operation(summary = "Manager duyệt: chọn thời hạn (DAY, UNTIL_DATE, UNTIL_RETURN) và Groom trực thay cho mỗi ngựa")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public GroomLeaveResponse approve(@PathVariable Long id, @Valid @RequestBody ApproveGroomLeaveRequest request,
                                      @AuthenticationPrincipal AuthUser user) {
        return service.approve(id, request, user);
    }

    @Operation(summary = "Manager từ chối yêu cầu nghỉ")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public GroomLeaveResponse reject(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return service.reject(id, request.reason(), user);
    }

    @Operation(summary = "Groom chính quay lại (Groom tự báo hoặc Manager ghi nhận): kết thúc trực thay của yêu cầu này")
    @PostMapping("/{id}/return")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','GROOM')")
    public GroomLeaveResponse markReturned(@PathVariable Long id, @RequestBody(required = false) GroomReturnRequest request,
                                           @AuthenticationPrincipal AuthUser user) {
        return service.markReturned(id, request, user);
    }
}
