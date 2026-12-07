package com.rtms.controller;

import com.rtms.dto.response.TrainingTemplateResponse;
import com.rtms.service.TrainingPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Flow 02 - Giáo án huấn luyện")
@RestController
@RequiredArgsConstructor
public class TrainingTemplateController {

    private final TrainingPlanService planService;

    @Operation(summary = "Danh sách giáo án mẫu đang dùng (Nền tảng, Tăng tải, Đỉnh cao, Giảm tải, Hồi phục)")
    @GetMapping("/api/training-templates")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public List<TrainingTemplateResponse> list() {
        return planService.listTemplates();
    }
}
