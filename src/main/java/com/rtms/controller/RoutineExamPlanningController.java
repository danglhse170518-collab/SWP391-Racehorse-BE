package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.RoutineExamPlanRequest;
import com.rtms.dto.response.RoutineExamPlanningResponse;
import com.rtms.service.RoutineExamPlanningService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/routine-exams/plans")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLUB_MANAGER')")
public class RoutineExamPlanningController {
    private final RoutineExamPlanningService planning;

    @GetMapping
    public RoutineExamPlanningResponse overview() {
        return planning.overview();
    }

    @PutMapping("/{areaId}")
    public RoutineExamPlanningResponse.Plan save(@PathVariable Integer areaId,
            @Valid @RequestBody RoutineExamPlanRequest request, @AuthenticationPrincipal AuthUser actor) {
        return planning.save(areaId, request, actor);
    }

    @DeleteMapping("/{areaId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Integer areaId, @AuthenticationPrincipal AuthUser actor) {
        planning.remove(areaId, actor);
    }
}
