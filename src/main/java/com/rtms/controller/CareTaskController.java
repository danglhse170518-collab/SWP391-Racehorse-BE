package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ConfirmCareTaskRequest;
import com.rtms.dto.request.CreateCareTaskRequest;
import com.rtms.dto.request.ReassignCareTaskRequest;
import com.rtms.dto.response.CareTaskResponse;
import com.rtms.dto.response.MessageResponse;
import com.rtms.entity.enums.CareTaskStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.CareTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Flow 04 - Việc chăm sóc hằng ngày")
@RestController
@RequiredArgsConstructor
public class CareTaskController {

    private final CareTaskService careTaskService;

    @Operation(summary = "Groom: việc hôm nay của tôi, quá hạn lên đầu")
    @GetMapping("/api/care-tasks/today")
    @PreAuthorize("hasRole('GROOM')")
    public List<CareTaskResponse> myToday(@AuthenticationPrincipal AuthUser user) {
        return careTaskService.myToday(user);
    }

    @Operation(summary = "Việc của một ngày (lọc theo Groom, trạng thái, chỉ quá hạn)")
    @GetMapping("/api/care-tasks")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN')")
    public List<CareTaskResponse> ofDay(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                        @RequestParam(required = false) Long groomId,
                                        @RequestParam(required = false) CareTaskStatus status,
                                        @RequestParam(defaultValue = "false") boolean overdue) {
        return careTaskService.ofDay(date, groomId, status, overdue);
    }

    @Operation(summary = "Head Trainer/Vet thêm việc phụ (tắm ngựa, ngâm đá)")
    @PostMapping("/api/care-tasks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN')")
    public CareTaskResponse createExtra(@Valid @RequestBody CreateCareTaskRequest request,
                                        @AuthenticationPrincipal AuthUser user) {
        return careTaskService.createExtra(request, user);
    }

    @Operation(summary = "Groom xác nhận việc: lượng thực tế, lý do khi lệch, ghi chú, dấu hiệu bất thường")
    @PostMapping("/api/care-tasks/{id}/confirm")
    @PreAuthorize("hasRole('GROOM')")
    public CareTaskResponse confirm(@PathVariable Long id, @Valid @RequestBody ConfirmCareTaskRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return careTaskService.confirm(id, request, user);
    }

    @Operation(summary = "Club Manager giao lại việc cho Groom khác")
    @PutMapping("/api/care-tasks/{id}/reassign")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public CareTaskResponse reassign(@PathVariable Long id, @Valid @RequestBody ReassignCareTaskRequest request) {
        return careTaskService.reassign(id, request);
    }

    @Operation(summary = "Club Manager sinh lại việc của hôm nay (không tạo trùng) – dùng khi vừa thêm ngựa/khẩu phần")
    @PostMapping("/api/care-tasks/generate")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public MessageResponse generateToday() {
        int created = careTaskService.generateFor(LocalDate.now());
        return new MessageResponse("Đã tạo " + created + " việc chăm sóc mới cho hôm nay.");
    }

    @Operation(summary = "Nhật ký chăm sóc của ngựa (mặc định 30 ngày gần nhất)")
    @GetMapping("/api/horses/{horseId}/care-log")
    @PreAuthorize("isAuthenticated()")
    public PageResponse<CareTaskResponse> careLog(@PathVariable Long horseId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  @AuthenticationPrincipal AuthUser user) {
        return careTaskService.careLog(horseId, from, to, page, size, user);
    }
}
