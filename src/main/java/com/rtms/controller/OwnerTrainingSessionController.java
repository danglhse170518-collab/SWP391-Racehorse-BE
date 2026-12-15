package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.TrainingSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Flow 02 - Chủ ngựa xem buổi tập")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequiredArgsConstructor
public class OwnerTrainingSessionController {

    private final TrainingSessionService sessionService;

    @Operation(summary = "Chủ ngựa xem lịch sắp tới và kết quả buổi tập của ngựa mình (phân trang, mới nhất trước; kết quả chỉ hiện sau khi đã đánh giá)")
    @GetMapping("/api/owner/horses/{horseId}/training-sessions")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public PageResponse<TrainingSessionResponse> list(@PathVariable Long horseId,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size,
                                                      @AuthenticationPrincipal AuthUser user) {
        return sessionService.listForOwner(horseId, page, size, user);
    }
}
