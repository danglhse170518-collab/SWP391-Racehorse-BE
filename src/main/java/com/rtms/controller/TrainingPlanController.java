package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateTrainingPlanRequest;
import com.rtms.dto.request.RestoreTrainingPlanRequest;
import com.rtms.dto.request.UpdateTrainingPlanRequest;
import com.rtms.dto.response.TrainingPlanResponse;
import com.rtms.dto.response.UncoveredHorseResponse;
import com.rtms.entity.enums.PlanStatus;
import com.rtms.entity.enums.TrainingPhase;
import com.rtms.response.PageResponse;
import com.rtms.service.TrainingPlanService;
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
public class TrainingPlanController {

    private final TrainingPlanService planService;

    @Operation(summary = "Head Trainer phụ trách lập giáo án từ giáo án mẫu (kiểm tra sức khoẻ, khoá huấn luyện, Hồi phục sau khoá)")
    @PostMapping("/api/training-plans")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingPlanResponse create(@Valid @RequestBody CreateTrainingPlanRequest request,
                                       @AuthenticationPrincipal AuthUser user) {
        return planService.create(request, user);
    }

    @Operation(summary = "Danh sách giáo án (lọc theo ngựa, HLV, giai đoạn, trạng thái; chủ ngựa bắt buộc chọn ngựa của mình)")
    @GetMapping("/api/training-plans")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER','HORSE_OWNER')")
    public PageResponse<TrainingPlanResponse> list(@RequestParam(required = false) Long horseId,
                                                   @RequestParam(required = false) Long trainerId,
                                                   @RequestParam(required = false) TrainingPhase phase,
                                                   @RequestParam(required = false) PlanStatus status,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size,
                                                   @AuthenticationPrincipal AuthUser user) {
        return planService.list(horseId, trainerId, phase, status, page, size, user);
    }

    @Operation(summary = "Ngựa Đủ điều kiện chưa có giáo án đang áp dụng (ngựa lâu chưa có giáo án lên đầu)")
    @GetMapping("/api/training-plans/uncovered-horses")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public List<UncoveredHorseResponse> uncoveredHorses(@AuthenticationPrincipal AuthUser user) {
        return planService.uncoveredHorses(user);
    }

    @Operation(summary = "Chi tiết giáo án kèm các buổi tập")
    @GetMapping("/api/training-plans/{id}")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER','HORSE_OWNER')")
    public TrainingPlanResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return planService.get(id, user);
    }

    @Operation(summary = "Head Trainer phụ trách sửa giáo án đang áp dụng (tên, mục tiêu, ngày kết thúc, số buổi/tuần, cự ly, tỷ lệ); "
            + "400 nếu đã đóng/quá hạn; 409 PLAN_SESSIONS_OUT_OF_RANGE (kèm danh sách buổi) hoặc PLAN_VERSION_CONFLICT")
    @PutMapping("/api/training-plans/{id}")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingPlanResponse update(@PathVariable Long id, @Valid @RequestBody UpdateTrainingPlanRequest request,
                                       @AuthenticationPrincipal AuthUser user) {
        return planService.update(id, request, user);
    }

    @Operation(summary = "Khôi phục giáo án đã đóng với thời gian mới, giữ nguyên lịch sử buổi tập")
    @PutMapping("/api/training-plans/{id}/restore")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingPlanResponse restore(@PathVariable Long id, @Valid @RequestBody RestoreTrainingPlanRequest request,
                                        @AuthenticationPrincipal AuthUser user) {
        return planService.restore(id, request, user);
    }

    @DeleteMapping("/api/training-plans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public void delete(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        planService.delete(id, user);
    }

    @Operation(summary = "Đóng giáo án: các buổi chưa tập từ ngày mai trở đi bị huỷ")
    @PutMapping("/api/training-plans/{id}/close")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public TrainingPlanResponse close(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return planService.close(id, user);
    }
}
