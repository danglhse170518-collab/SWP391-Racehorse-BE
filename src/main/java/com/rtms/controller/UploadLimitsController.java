package com.rtms.controller;

import com.rtms.service.UploadPolicyService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/upload-limits")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class UploadLimitsController {
    private final UploadPolicyService policy;

    @GetMapping
    public UploadPolicyService.Limits get() {
        return policy.limits();
    }
}
