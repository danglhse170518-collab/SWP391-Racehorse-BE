package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.OwnerProfileRequest;
import com.rtms.dto.response.OwnerProfileResponse;
import com.rtms.service.OwnerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Hồ sơ chủ ngựa")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/owner/profile")
@PreAuthorize("hasRole('HORSE_OWNER')")
@RequiredArgsConstructor
public class OwnerProfileController {

    private final OwnerProfileService ownerProfileService;

    @Operation(summary = "Xem hồ sơ chủ ngựa (địa chỉ, CCCD, mã số thuế)")
    @GetMapping
    public OwnerProfileResponse get(@AuthenticationPrincipal AuthUser me) {
        return ownerProfileService.get(me);
    }

    @Operation(summary = "Cập nhật hồ sơ chủ ngựa – bắt buộc trước khi nộp hồ sơ ngựa đầu tiên")
    @PutMapping
    public OwnerProfileResponse update(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody OwnerProfileRequest request) {
        return ownerProfileService.update(me, request);
    }
}
