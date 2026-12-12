package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.service.EmergencyTrainingLockService;
import com.rtms.service.EmergencyTrainingLockService.Reason;
import com.rtms.service.EmergencyTrainingLockService.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/horses/{horseId}/training-lock")
@RequiredArgsConstructor
@PreAuthorize("hasRole('VETERINARIAN')")
public class EmergencyTrainingLockController {
    private final EmergencyTrainingLockService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('VETERINARIAN','HEAD_TRAINER','CLUB_MANAGER','HORSE_OWNER')")
    public java.util.List<EmergencyTrainingLockService.History> history(@PathVariable Long horseId,
                                                                       @AuthenticationPrincipal AuthUser user) {
        return service.history(horseId, user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result place(@PathVariable Long horseId, @Valid @RequestBody Reason request,
                        @AuthenticationPrincipal AuthUser user) {
        return service.place(horseId, user.id(), request.reason());
    }

    @PostMapping("/lift")
    public Result lift(@PathVariable Long horseId, @Valid @RequestBody Reason request,
                       @AuthenticationPrincipal AuthUser user) {
        return service.lift(horseId, user.id(), request.reason());
    }
}
