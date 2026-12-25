package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.service.TrainerDeleteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('HEAD_TRAINER')")
public class TrainerDeleteController {
    private final TrainerDeleteService deletes;

    @DeleteMapping("/api/training-templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void template(@PathVariable Integer id, @AuthenticationPrincipal AuthUser user) {
        deletes.template(id, user);
    }

    @DeleteMapping("/api/training-plans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void plan(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        deletes.plan(id, user);
    }

    @DeleteMapping("/api/training-sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void session(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        deletes.session(id, user);
    }

    @DeleteMapping("/api/diet-plans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void diet(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        deletes.diet(id, user);
    }
}
