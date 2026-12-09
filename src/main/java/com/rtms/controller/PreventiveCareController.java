package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.entity.PreventiveCare.Status;
import com.rtms.service.PreventiveCareService;
import com.rtms.service.PreventiveCareService.CreateRequest;
import com.rtms.service.PreventiveCareService.DatesRequest;
import com.rtms.service.PreventiveCareService.View;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/preventive-care")
@RequiredArgsConstructor
@PreAuthorize("hasRole('VETERINARIAN')")
public class PreventiveCareController {
    private final PreventiveCareService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('VETERINARIAN','CLUB_MANAGER')")
    public List<View> list(@RequestParam(required = false) Long horseId, @RequestParam(required = false) Status status) {
        return service.list(horseId, status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public View create(@Valid @RequestBody CreateRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public View update(@PathVariable Long id, @Valid @RequestBody DatesRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/complete")
    public View complete(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.complete(id, user.id());
    }

    @PostMapping("/{id}/cancel")
    public View cancel(@PathVariable Long id) {
        return service.cancel(id);
    }
}
