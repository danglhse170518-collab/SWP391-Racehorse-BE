package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordVitalSignsRequest;
import com.rtms.dto.response.PendingVitalSessionResponse;
import com.rtms.dto.response.VitalSignResponse;
import com.rtms.service.VitalSignService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 02 - Chỉ số sinh tồn và cảnh báo")
@RestController
@RequiredArgsConstructor
public class VitalSignController {

    private final VitalSignService vitalSignService;

    @Operation(summary = "Bác sĩ thú y xem các buổi Vừa/Nặng đang chờ nhập chỉ số (còn trong 24h), kèm hạn cuối")
    @GetMapping("/api/training-sessions/pending-vitals")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public List<PendingVitalSessionResponse> pending(@AuthenticationPrincipal AuthUser user) {
        return vitalSignService.pending(user);
    }

    @Operation(summary = "Bác sĩ thú y nhập chỉ số sau buổi tập (trong 24h với buổi Vừa/Nặng); vượt ngưỡng thì tạo cảnh báo")
    @PostMapping("/api/training-sessions/{sessionId}/vital-signs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('VETERINARIAN')")
    public VitalSignResponse record(@PathVariable Long sessionId, @Valid @RequestBody RecordVitalSignsRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return vitalSignService.record(sessionId, request, user);
    }
}
