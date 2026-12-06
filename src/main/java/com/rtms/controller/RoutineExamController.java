package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RoutineExamRequest;
import com.rtms.dto.response.RoutineExamResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.RoutineExamService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/horses/{id}/routine-exams")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('VETERINARIAN')")
public class RoutineExamController {
    private final RoutineExamService exams;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoutineExamResponse record(@PathVariable Long id, @AuthenticationPrincipal AuthUser me,
                                      @Valid @RequestBody RoutineExamRequest request) {
        return exams.record(id, me, request);
    }

    @GetMapping
    public PageResponse<RoutineExamResponse> history(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return exams.history(id, page, size);
    }
}
