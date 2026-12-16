package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.HandleCancelRequestRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.response.SessionCancelRequestResponse;
import com.rtms.entity.enums.CancelRequestStatus;
import com.rtms.service.SessionCancelRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 02 - Yêu cầu huỷ buổi tập")
@RestController
@RequiredArgsConstructor
public class SessionCancelRequestController {

    private final SessionCancelRequestService service;

    @Operation(summary = "Groom được giao báo ngựa có vấn đề và xin huỷ buổi tập chưa bắt đầu (kể cả trong ngày tập); Head Trainer, bác sĩ và Manager được báo")
    @PostMapping("/api/training-sessions/{id}/cancel-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('GROOM')")
    public SessionCancelRequestResponse create(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                               @AuthenticationPrincipal AuthUser user) {
        return service.create(id, request.reason(), user);
    }

    @Operation(summary = "Danh sách yêu cầu huỷ buổi tập: Head Trainer (ngựa mình phụ trách), Manager (tất cả), Groom (của mình); lọc theo status")
    @GetMapping("/api/training-session-cancel-requests")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER','GROOM')")
    public List<SessionCancelRequestResponse> list(@RequestParam(required = false) CancelRequestStatus status,
                                                   @AuthenticationPrincipal AuthUser user) {
        return service.list(status, user);
    }

    @Operation(summary = "Head Trainer phụ trách duyệt: huỷ buổi tập (ghi chú tuỳ chọn)")
    @PostMapping("/api/training-session-cancel-requests/{id}/approve")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public SessionCancelRequestResponse approve(@PathVariable Long id,
                                                @Valid @RequestBody(required = false) HandleCancelRequestRequest request,
                                                @AuthenticationPrincipal AuthUser user) {
        return service.approve(id, request == null ? null : request.note(), user);
    }

    @Operation(summary = "Head Trainer phụ trách từ chối kèm lý do; buổi tập giữ nguyên")
    @PostMapping("/api/training-session-cancel-requests/{id}/reject")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public SessionCancelRequestResponse reject(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                               @AuthenticationPrincipal AuthUser user) {
        return service.reject(id, request.reason(), user);
    }
}
