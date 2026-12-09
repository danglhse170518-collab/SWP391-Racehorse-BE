package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.service.StableManagementService;
import com.rtms.service.StableManagementService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@PreAuthorize("hasRole('CLUB_MANAGER')")
@RequiredArgsConstructor
public class StableManagementController {
    private final StableManagementService service;

    @GetMapping("/stable-areas")
    public List<AreaView> areas() {
        return service.listAreas();
    }

    @PostMapping("/stable-areas")
    @ResponseStatus(HttpStatus.CREATED)
    public AreaView createArea(@Valid @RequestBody AreaRequest request, @AuthenticationPrincipal AuthUser user) {
        return service.saveArea(null, request, user.id());
    }

    @PutMapping("/stable-areas/{id}")
    public AreaView updateArea(@PathVariable Integer id, @Valid @RequestBody AreaRequest request,
                               @AuthenticationPrincipal AuthUser user) {
        return service.saveArea(id, request, user.id());
    }

    @GetMapping("/stalls")
    public List<StallView> stalls(@RequestParam(required = false) Integer areaId) {
        return service.board(areaId);
    }

    @PostMapping("/stalls")
    @ResponseStatus(HttpStatus.CREATED)
    public StallView createStall(@Valid @RequestBody StallRequest request, @AuthenticationPrincipal AuthUser user) {
        return service.saveStall(null, request, user.id());
    }

    @PutMapping("/stalls/{id}")
    public StallView updateStall(@PathVariable Integer id, @Valid @RequestBody StallRequest request,
                                 @AuthenticationPrincipal AuthUser user) {
        return service.saveStall(id, request, user.id());
    }

    @PatchMapping("/stalls/{id}/status")
    public StallView changeStatus(@PathVariable Integer id, @Valid @RequestBody StatusRequest request,
                                  @AuthenticationPrincipal AuthUser user) {
        return service.changeStatus(id, request.status(), user.id());
    }

    @PostMapping("/horses/{horseId}/stall-assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public PlacementView place(@PathVariable Long horseId, @Valid @RequestBody PlacementRequest request,
                               @AuthenticationPrincipal AuthUser user) {
        return service.place(horseId, request, user.id());
    }

    @GetMapping("/horses/{horseId}/stall-assignments")
    public List<PlacementView> history(@PathVariable Long horseId) {
        return service.history(horseId);
    }
}
