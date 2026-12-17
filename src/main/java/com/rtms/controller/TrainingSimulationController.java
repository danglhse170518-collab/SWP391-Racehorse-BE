package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.SaveSimulationBatchRequest;
import com.rtms.dto.response.TrainingSimulationResponses.*;
import com.rtms.service.TrainingSimulationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@Tag(name = "Flow 02 - Mô phỏng buổi tập")
@RestController
@RequiredArgsConstructor
public class TrainingSimulationController {

    private final TrainingSimulationService simulations;

    @Operation(summary = "Bắt đầu ghi mô phỏng: BE cấp runId và khoá một người ghi; buổi đang có lượt ACTIVE (chưa bỏ dở quá 2 phút) trả 409 SIMULATION_RUN_ACTIVE")
    @PostMapping("/api/training-sessions/{id}/simulation/runs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','GROOM')")
    public Run start(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return simulations.start(id, user);
    }

    @Operation(summary = "Lưu một lô điểm mô phỏng, upsert theo (runId, elapsedMs), không xoá điểm cũ; trả lastSavedElapsedMs")
    @PutMapping("/api/training-sessions/{id}/simulation")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','GROOM')")
    public Run save(@PathVariable Long id, @Valid @RequestBody SaveSimulationBatchRequest request,
                    @AuthenticationPrincipal AuthUser user) {
        return simulations.saveBatch(id, request, user);
    }

    @Operation(summary = "Điểm mô phỏng đã lưu của buổi tập kèm lastSavedElapsedMs; buổi chưa có dữ liệu trả hasData=false. "
            + "Không truyền runId: ưu tiên lượt ACTIVE rồi lượt mới nhất có điểm. Có runId: trả đúng lượt đó (ACTIVE/EXPIRED/CLOSED), "
            + "400 nếu sai UUID, 404 nếu không có hoặc thuộc buổi khác; không mở lại lượt và không đổi người ghi. "
            + "Lượt ACTIVE bỏ dở quá 2 phút hiện là EXPIRED, lượt ACTIVE của buổi DONE/CANCELED hiện là CLOSED (GET chuẩn hoá trạng thái như vậy)")
    @GetMapping("/api/training-sessions/{id}/simulation")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER','VETERINARIAN','GROOM')")
    public Session get(@PathVariable Long id,
                       @Parameter(description = "Lượt mô phỏng cần xem; bỏ trống để dùng lượt mặc định") @RequestParam(required = false) UUID runId,
                       @AuthenticationPrincipal AuthUser user) {
        return simulations.getForSession(id, runId, user);
    }

    @Operation(summary = "Các lượt mô phỏng đã lưu của một ngựa, phân trang, mới nhất theo ngày buổi tập (lọc from/to tùy chọn)")
    @GetMapping("/api/horses/{horseId}/training-simulations")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER','VETERINARIAN')")
    public Page<HorseItem> listForHorse(@PathVariable Long horseId,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size,
                                        @AuthenticationPrincipal AuthUser user) {
        return simulations.listForHorse(horseId, from, to, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)), user);
    }
}
