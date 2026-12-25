package com.rtms.controller;

import com.rtms.entity.enums.AlertMetric;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import com.rtms.config.security.AuthUser;
import com.rtms.dto.response.ThresholdAlertResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.ThresholdAlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 02 - Chỉ số sinh tồn và cảnh báo")
@RestController
@RequiredArgsConstructor
public class ThresholdAlertController {

    private final ThresholdAlertService alertService;

    public record CreateAlert(@NotNull Long vitalSignId, @NotNull AlertMetric metric,
                              @NotNull @Positive @Digits(integer = 5, fraction = 1) BigDecimal threshold) {}
    public record EditAlert(@NotNull @Positive @Digits(integer = 5, fraction = 1) BigDecimal threshold) {}

    @GetMapping("/api/threshold-alerts/readings")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public List<ThresholdAlertService.Reading> readings(@RequestParam Long horseId, @AuthenticationPrincipal AuthUser user) {
        return alertService.readings(horseId, user);
    }

    @PostMapping("/api/threshold-alerts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public ThresholdAlertResponse create(@Valid @RequestBody CreateAlert body, @AuthenticationPrincipal AuthUser user) {
        return alertService.create(body.vitalSignId(), body.metric(), body.threshold(), user);
    }

    @PutMapping("/api/threshold-alerts/{id}")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public ThresholdAlertResponse edit(@PathVariable Long id, @Valid @RequestBody EditAlert body,
                                       @AuthenticationPrincipal AuthUser user) {
        return alertService.edit(id, body.threshold(), user);
    }

    @DeleteMapping("/api/threshold-alerts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public void delete(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        alertService.delete(id, user);
    }

    @Operation(summary = "Danh sách cảnh báo chỉ số vượt ngưỡng (chưa xử lý lên đầu; lọc theo ngựa, đã/chưa xử lý)")
    @GetMapping("/api/threshold-alerts")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER')")
    public PageResponse<ThresholdAlertResponse> list(@RequestParam(required = false) Long horseId,
                                                     @RequestParam(required = false) Boolean handled,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return alertService.list(horseId, handled, page, size);
    }

    @Operation(summary = "Đánh dấu cảnh báo đã xử lý (Head Trainer phụ trách hoặc bác sĩ thú y; một lần)")
    @PutMapping("/api/threshold-alerts/{id}/handle")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN')")
    public ThresholdAlertResponse handle(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return alertService.handle(id, user);
    }
}
