package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ClubHolidayRequest;
import com.rtms.dto.request.VetShiftRequest;
import com.rtms.dto.response.VetShiftResponse;
import com.rtms.service.VetShiftService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLUB_MANAGER')")
public class VetShiftController {
    private final VetShiftService service;
    private final com.rtms.service.VetTimetableService timetable;

    @GetMapping("/api/vet-shifts/timetable")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','VETERINARIAN')")
    public com.rtms.service.VetTimetableService.Week timetable(
            @RequestParam LocalDate weekOf, @RequestParam(required = false) Long vetId,
            @AuthenticationPrincipal AuthUser actor) {
        return timetable.week(weekOf, vetId, actor);
    }

    @GetMapping("/api/vet-shifts")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','VETERINARIAN')")
    public List<VetShiftResponse> list(@RequestParam LocalDate weekOf, @AuthenticationPrincipal AuthUser actor) {
        return service.week(weekOf, actor);
    }

    @PostMapping("/api/vet-shifts")
    @ResponseStatus(HttpStatus.CREATED)
    public VetShiftResponse create(@Valid @RequestBody VetShiftRequest request) {
        return service.create(request);
    }

    @PutMapping("/api/vet-shifts/{id}")
    public VetShiftResponse update(@PathVariable Long id, @Valid @RequestBody VetShiftRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/api/vet-shifts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PostMapping("/api/vet-shifts/generate-week")
    public List<VetShiftResponse> generateWeek(@RequestParam LocalDate weekOf) {
        return service.generateWeek(weekOf);
    }

    public record HolidayResponse(LocalDate date, String name) {}

    @GetMapping("/api/club-holidays")
    public List<HolidayResponse> holidays() {
        return service.holidays().stream().map(h -> new HolidayResponse(h.getDate(), h.getName())).toList();
    }

    @PutMapping("/api/club-holidays/{date}")
    public HolidayResponse saveHoliday(@PathVariable LocalDate date, @Valid @RequestBody ClubHolidayRequest request) {
        var holiday = service.saveHoliday(date, request.name());
        return new HolidayResponse(holiday.getDate(), holiday.getName());
    }

    @DeleteMapping("/api/club-holidays/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteHoliday(@PathVariable LocalDate date) {
        service.deleteHoliday(date);
    }
}
