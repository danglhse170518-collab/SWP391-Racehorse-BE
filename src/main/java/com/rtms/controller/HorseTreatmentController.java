package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.enums.ShiftType;
import java.time.LocalDate;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.dto.response.HorseMedicalHistoryResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.HorseTreatmentService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('VETERINARIAN')")
public class HorseTreatmentController {
    private final HorseTreatmentService treatment;
    private final com.rtms.service.HorseService horses;
    private final com.rtms.service.TreatmentMonitoringService monitoring;

    @GetMapping("/api/horses/{id}/monitoring-plan")
    public com.rtms.service.TreatmentMonitoringService.View monitoringPlan(@PathVariable Long id, @AuthenticationPrincipal AuthUser me) {
        // Enforce the same access rules as the full clinical history.
        horses.medicalHistory(id, me, false, 0, 1);
        return monitoring.current(id);
    }
    private final com.rtms.service.InjuryCheckService checks;

    @GetMapping("/api/horses/{id}/injury-checks")
    public com.rtms.service.InjuryCheckService.Week checks(@PathVariable Long id,
            @RequestParam java.time.LocalDate weekOf) {
        return checks.week(id, weekOf);
    }

    @PostMapping("/api/horses/{id}/injury-checks/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public com.rtms.service.InjuryCheckService.Template plan(@PathVariable Long id,
            @AuthenticationPrincipal AuthUser me,
            @Valid @RequestBody com.rtms.service.InjuryCheckService.PlanRequest request) {
        return checks.plan(id, me.id(), request);
    }

    @PostMapping("/api/horses/{id}/injury-checks")
    @ResponseStatus(HttpStatus.CREATED)
    public com.rtms.service.InjuryCheckService.Entry check(@PathVariable Long id,
            @AuthenticationPrincipal AuthUser me,
            @RequestParam(required = false) Long planId,
            @RequestParam(required = false) LocalDate checkDate,
            @RequestParam(required = false) ShiftType shift,
            @Valid @RequestBody com.rtms.service.InjuryCheckService.Form form) {
        return checks.submitCurrent(id, me.id(), form, planId, checkDate, shift);
    }

    @PostMapping("/api/horses/{id}/injury-checks/clearance")
    @ResponseStatus(HttpStatus.CREATED)
    public com.rtms.service.InjuryCheckService.Entry clearance(@PathVariable Long id,
            @AuthenticationPrincipal AuthUser me, @RequestParam(required = false) Long planId,
            @Valid @RequestBody com.rtms.service.InjuryCheckService.Form form) {
        return checks.clearance(id, me.id(), form, planId);
    }

    @PostMapping("/api/horses/{id}/injury-checks/supplements")
    @ResponseStatus(HttpStatus.CREATED)
    public com.rtms.service.InjuryCheckService.Entry supplement(@PathVariable Long id,
            @AuthenticationPrincipal AuthUser me, @RequestParam LocalDate checkDate, @RequestParam ShiftType shift,
            @RequestParam(required = false) Long planId,
            @Valid @RequestBody com.rtms.service.InjuryCheckService.Form form) {
        return checks.supplement(id, me.id(), form, planId, checkDate, shift);
    }

    @PostMapping("/api/incidents/{id}/exam")
    @ResponseStatus(HttpStatus.CREATED)
    public HorseTreatmentService.Examination examine(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                                     @Valid @RequestBody TreatmentExamRequest request) {
        return treatment.examineIncident(id, me, request);
    }

    @GetMapping("/api/treatment/injury-locations")
    public List<String> locations() {
        return HorseTreatmentService.INJURY_LOCATIONS;
    }

    @GetMapping("/api/treatment/health-map")
    @PreAuthorize("hasAnyRole('VETERINARIAN','CLUB_MANAGER','HEAD_TRAINER')")
    public List<HorseTreatmentService.StallHealth> healthMap() {
        return treatment.healthMap();
    }

    @PatchMapping("/api/medical-records/{id}")
    public HorseMedicalHistoryResponse edit(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                            @Valid @RequestBody TreatmentExamRequest.Edit request) {
        return treatment.edit(id, me, request);
    }

    @PostMapping("/api/medical-records/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public HorseMedicalHistoryResponse note(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                            @Valid @RequestBody TreatmentExamRequest.Note request) {
        return treatment.addNote(id, me, request.note());
    }

    @GetMapping("/api/treatment/queue")
    public PageResponse<HorseTreatmentService.TreatmentHorse> queue(@AuthenticationPrincipal AuthUser me, @RequestParam(defaultValue = "0") int page,
                                                                    @RequestParam(defaultValue = "20") int size) {
        return treatment.queue(me.id(), page, size);
    }

    @GetMapping("/api/horses/{id}/treatment-exams")
    public PageResponse<HorseMedicalHistoryResponse> history(@PathVariable Long id,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        return treatment.history(id, page, size);
    }

    @PostMapping("/api/horses/{id}/treatment-exams")
    @ResponseStatus(HttpStatus.CREATED)
    public HorseMedicalHistoryResponse record(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                        @Valid @RequestBody TreatmentExamRequest request) {
        return treatment.record(id, me, request);
    }
}
