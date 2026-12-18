package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.TrainingTemplateRequest;
import com.rtms.dto.response.TrainingTemplateResponse;
import com.rtms.service.TrainingPlanService;
import com.rtms.service.TrainingTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Flow 02 - Giáo án huấn luyện")
@RestController
@RequiredArgsConstructor
public class TrainingTemplateController {

    private final TrainingPlanService planService;
    private final TrainingTemplateService templateService;

    @Operation(summary = "Danh sách giáo án mẫu đang dùng, kèm version, createdByName, editable. ?servicePackage=BASIC|ADVANCED để lọc theo gói")
    @GetMapping("/api/training-templates")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public List<TrainingTemplateResponse> list(@AuthenticationPrincipal AuthUser user,
                                               @RequestParam(required = false) com.rtms.entity.enums.ServicePackage servicePackage) {
        return planService.listTemplates(user, servicePackage);
    }

    @Operation(summary = "Head Trainer tạo giáo án mẫu (bắt buộc servicePackage, không cần phase). 400 sai giá trị hoặc vượt giới hạn gói, 409 TEMPLATE_NAME_TAKEN")
    @PostMapping("/api/training-templates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingTemplateResponse create(@Valid @RequestBody TrainingTemplateRequest request,
                                           @AuthenticationPrincipal AuthUser user) {
        return templateService.create(request, user);
    }

    @Operation(summary = "Head Trainer sửa giáo án mẫu (kể cả mẫu khởi tạo). 409 TEMPLATE_VERSION_CONFLICT hoặc TEMPLATE_NAME_TAKEN")
    @PutMapping("/api/training-templates/{id}")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingTemplateResponse update(@PathVariable Integer id, @Valid @RequestBody TrainingTemplateRequest request,
                                           @AuthenticationPrincipal AuthUser user) {
        return templateService.update(id, request, user);
    }
}
