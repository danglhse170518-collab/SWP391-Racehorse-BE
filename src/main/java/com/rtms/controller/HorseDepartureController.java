package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RecordDepartureRequest;
import com.rtms.dto.response.HorseDepartureResponse;
import com.rtms.service.HorseDepartureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Ngựa rời trung tâm")
@RestController
@RequiredArgsConstructor
public class HorseDepartureController {

    private final HorseDepartureService service;

    @Operation(summary = "Club Manager ghi ngựa rời trung tâm (BR-10): giải phóng ô chuồng, huỷ buổi tập, việc chăm sóc, "
            + "lượt đua sắp tới; đóng giáo án, khẩu phần, lịch phòng ngừa")
    @PostMapping("/api/horses/{id}/departure")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseDepartureResponse depart(@PathVariable Long id, @Valid @RequestBody RecordDepartureRequest request,
                                         @AuthenticationPrincipal AuthUser user) {
        return service.depart(id, request, user);
    }
}
