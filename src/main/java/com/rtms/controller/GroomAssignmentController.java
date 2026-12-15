package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AssignHorseGroomRequest;
import com.rtms.dto.request.CreateGroomCoverageRequest;
import com.rtms.dto.request.GroomReturnRequest;
import com.rtms.dto.response.GroomCoverageResponse;
import com.rtms.dto.response.GroomWorkloadResponse;
import com.rtms.dto.response.HorseGroomResponse;
import com.rtms.service.GroomAssignmentService;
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
public class GroomAssignmentController {
    private final GroomAssignmentService service;

    @Operation(summary = "Manager giao hẳn ngựa cho Groom chính mới (tối đa 2 ngựa mỗi Groom, tính cả ngựa trực thay)")
    @PutMapping("/api/horses/{id}/groom")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseGroomResponse assign(@PathVariable Long id, @Valid @RequestBody AssignHorseGroomRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return service.assignPrimary(id, request, user);
    }

    @Operation(summary = "Số ngựa của từng Groom; overLimit=true chỉ lấy các Groom vượt 2 ngựa cần phân lại")
    @GetMapping("/api/grooms/workload")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<GroomWorkloadResponse> workload(@RequestParam(defaultValue = "false") boolean overLimit) {
        return service.workload(overLimit);
    }

    @Operation(summary = "Trực thay đang diễn ra hoặc sắp tới")
    @GetMapping("/api/groom-coverages")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<GroomCoverageResponse> current() {
        return service.current();
    }

    @Operation(summary = "Groom xem các ngựa mình đang hoặc sắp trực thay")
    @GetMapping("/api/groom-coverages/my")
    @PreAuthorize("hasRole('GROOM')")
    public List<GroomCoverageResponse> mine(@AuthenticationPrincipal AuthUser user) {
        return service.mine(user);
    }

    @Operation(summary = "Manager bố trí trực thay một ngựa từ hôm nay (không qua yêu cầu nghỉ)")
    @PostMapping("/api/groom-coverages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public GroomCoverageResponse cover(@Valid @RequestBody CreateGroomCoverageRequest request,
                                       @AuthenticationPrincipal AuthUser user) {
        return service.cover(request, user);
    }

    @Operation(summary = "Manager kết thúc trực thay; Groom chính làm lại từ returnDate (trống là hôm nay)")
    @PostMapping("/api/groom-coverages/{id}/end")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public GroomCoverageResponse end(@PathVariable Long id, @RequestBody(required = false) GroomReturnRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return service.end(id, request == null ? null : request.returnDate(), user);
    }
}
