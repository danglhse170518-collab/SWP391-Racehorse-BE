package com.rtms.controller;

import com.rtms.dto.response.StallResponse;
import com.rtms.service.StallService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Chuồng")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/stalls")
@RequiredArgsConstructor
public class StallController {

    private final StallService stallService;

    @Operation(summary = "[Quản lý] Ô chuồng còn trống để xếp ngựa")
    @GetMapping("/available")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<StallResponse> available() {
        return stallService.available();
    }
}
