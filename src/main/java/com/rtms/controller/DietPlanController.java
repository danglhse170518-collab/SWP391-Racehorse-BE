package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ApproveDietPlanRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.SaveDietPlanRequest;
import com.rtms.dto.response.DietPlanResponse;
import com.rtms.entity.enums.DietPlanStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.DietPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 04 - Khẩu phần")
@RestController
@RequiredArgsConstructor
public class DietPlanController {

    private final DietPlanService dietPlanService;

    @Operation(summary = "Bước 1: Head Trainer đề xuất khẩu phần (sáng, trưa, tối)")
    @PostMapping("/api/diet-plans")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public DietPlanResponse propose(@Valid @RequestBody SaveDietPlanRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.propose(request, user);
    }

    @Operation(summary = "Head Trainer sửa khẩu phần chờ duyệt/bị trả lại và gửi duyệt lại")
    @PutMapping("/api/diet-plans/{id}")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public DietPlanResponse update(@PathVariable Long id, @Valid @RequestBody SaveDietPlanRequest request,
                                   @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.update(id, request, user);
    }

    @Operation(summary = "Bước 2: Vet duyệt khẩu phần (ngày áp dụng, mặc định hôm nay)")
    @PostMapping("/api/diet-plans/{id}/approve")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public DietPlanResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ApproveDietPlanRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.approve(id, request, user);
    }

    @Operation(summary = "Bước 2: Vet trả lại khẩu phần kèm ghi chú")
    @PostMapping("/api/diet-plans/{id}/return")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public DietPlanResponse returnPlan(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                       @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.returnPlan(id, request.reason(), user);
    }

    @Operation(summary = "Danh sách khẩu phần theo trạng thái")
    @GetMapping("/api/diet-plans")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public PageResponse<DietPlanResponse> list(@RequestParam(required = false) DietPlanStatus status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return dietPlanService.list(status, page, size);
    }

    @Operation(summary = "Chi tiết khẩu phần")
    @GetMapping("/api/diet-plans/{id}")
    @PreAuthorize("isAuthenticated()")
    public DietPlanResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.get(id, user);
    }

    @Operation(summary = "Các khẩu phần của một ngựa (tab Diet)")
    @GetMapping("/api/horses/{horseId}/diet-plans")
    @PreAuthorize("isAuthenticated()")
    public List<DietPlanResponse> byHorse(@PathVariable Long horseId, @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.byHorse(horseId, user);
    }

    @Operation(summary = "Khẩu phần đang áp dụng theo từng bữa (Groom xem trước khi cho ăn)")
    @GetMapping("/api/horses/{horseId}/diet")
    @PreAuthorize("isAuthenticated()")
    public DietPlanResponse active(@PathVariable Long horseId, @AuthenticationPrincipal AuthUser user) {
        return dietPlanService.activeForHorse(horseId, user);
    }
}
