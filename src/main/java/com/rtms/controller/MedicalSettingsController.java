package com.rtms.controller;

import com.rtms.service.CareTaskSettings;
import com.rtms.service.CareTaskSettings.Medical;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings/medical-care")
@PreAuthorize("hasRole('CLUB_MANAGER')")
@RequiredArgsConstructor
public class MedicalSettingsController {
    private final CareTaskSettings settings;

    @GetMapping
    public Medical read() {
        return settings.medical();
    }

    @PutMapping
    public Medical update(@Valid @RequestBody Medical request) {
        return settings.saveMedical(request);
    }
}
