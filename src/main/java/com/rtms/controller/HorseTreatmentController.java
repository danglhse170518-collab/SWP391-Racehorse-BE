package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.TreatmentExamRequest;
import com.rtms.dto.response.TreatmentExamResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.HorseTreatmentService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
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

    @GetMapping("/api/treatment/queue")
    public PageResponse<HorseTreatmentService.TreatmentHorse> queue(@RequestParam(defaultValue = "0") int page,
                                                                    @RequestParam(defaultValue = "20") int size) {
        return treatment.queue(page, size);
    }

    @GetMapping("/api/horses/{id}/treatment-exams")
    public PageResponse<TreatmentExamResponse> history(@PathVariable Long id,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "20") int size) {
        return treatment.history(id, page, size);
    }

    @PostMapping("/api/horses/{id}/treatment-exams")
    @ResponseStatus(HttpStatus.CREATED)
    public TreatmentExamResponse record(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                        @Valid @RequestBody TreatmentExamRequest request) {
        return treatment.record(id, me, request);
    }
}
