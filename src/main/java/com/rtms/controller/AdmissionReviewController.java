package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.AdmissionExamRequest;
import com.rtms.dto.request.AdmitRequest;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.AdmissionReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Main-flow 01 – phía câu lạc bộ: quản lý duyệt, hẹn ngày, đối chiếu giấy tờ, nhận ngựa; bác sĩ thú y khám. Người làm: BE3. */
@Tag(name = "Flow 01 – Duyệt hồ sơ nhập chuồng (quản lý, bác sĩ thú y)")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/admissions")
@RequiredArgsConstructor
public class AdmissionReviewController {

    private final AdmissionReviewService admissionReviewService;

    // ---------------------------------------------------------------- Quản lý câu lạc bộ

    @Operation(summary = "[Quản lý] Hàng chờ duyệt (mặc định: Đã nộp + Đã hẹn ngày đến)")
    @GetMapping
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PageResponse<AdmissionResponse> queue(@RequestParam(required = false) List<AdmissionStatus> status,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return admissionReviewService.queue(status, page, size);
    }

    @Operation(summary = "[Quản lý] Trả hồ sơ cho chủ ngựa bổ sung, kèm lý do")
    @PostMapping("/{id}/return")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse returnDossier(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                           @Valid @RequestBody ReasonRequest request) {
        return admissionReviewService.returnDossier(me, id, request.reason());
    }

    @Operation(summary = "[Quản lý] Hẹn ngày ngựa đến")
    @PostMapping("/{id}/schedule")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse schedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                      @Valid @RequestBody ScheduleArrivalRequest request) {
        return admissionReviewService.scheduleArrival(me, id, request.arrivalDate());
    }

    @Operation(summary = "[Quản lý] Ghi kết quả đối chiếu giấy tờ gốc và quét microchip")
    @PostMapping("/{id}/papers-check")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse papersCheck(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                         @Valid @RequestBody PapersCheckRequest request) {
        return admissionReviewService.checkPapers(me, id, request);
    }

    @Operation(summary = "[Quản lý] Nhận ngựa và xếp ô chuồng")
    @PostMapping("/{id}/admit")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse admit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                   @Valid @RequestBody AdmitRequest request) {
        return admissionReviewService.admit(me, id, request.stallId());
    }

    @Operation(summary = "[Quản lý] Từ chối hồ sơ, kèm lý do")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse reject(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @Valid @RequestBody ReasonRequest request) {
        return admissionReviewService.reject(me, id, request.reason());
    }

    // ---------------------------------------------------------------- Bác sĩ thú y

    @Operation(summary = "[Bác sĩ thú y] Danh sách ngựa đã hẹn ngày đến, chờ khám nhập chuồng")
    @GetMapping("/exam-queue")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public PageResponse<AdmissionResponse> examQueue(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return admissionReviewService.examQueue(page, size);
    }

    @Operation(summary = "[Bác sĩ thú y] Ghi kết quả khám nhập chuồng")
    @PostMapping("/{id}/exam")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public AdmissionResponse exam(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                  @Valid @RequestBody AdmissionExamRequest request) {
        return admissionReviewService.recordExam(me, id, request);
    }
}
