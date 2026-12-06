package com.rtms.controller;

import com.rtms.dto.request.SaveRaceRequest;
import com.rtms.dto.response.RaceEligibilityResponse;
import com.rtms.dto.response.RaceResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.RaceEntryService;
import com.rtms.service.RaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(name = "Flow 05 - Giải đua")
@RestController
@RequestMapping("/api/races")
@RequiredArgsConstructor
public class RaceController {

    private final RaceService raceService;
    private final RaceEntryService raceEntryService;

    @Operation(summary = "Lịch giải đua (mặc định từ hôm nay; includePast=true để xem cả giải đã qua)")
    @GetMapping
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','HORSE_OWNER')")
    public PageResponse<RaceResponse> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean includePast,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return raceService.search(from, to, includePast, page, size);
    }

    @Operation(summary = "Chi tiết giải đua")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','HORSE_OWNER')")
    public RaceResponse get(@PathVariable Long id) {
        return raceService.get(id);
    }

    @Operation(summary = "Club Manager thêm giải: ngày, địa điểm, cự ly, mặt đường, hạng, tuổi, lệ phí, hạn đăng ký")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public RaceResponse create(@Valid @RequestBody SaveRaceRequest request) {
        return raceService.create(request);
    }

    @Operation(summary = "Club Manager sửa giải chưa diễn ra (báo chủ ngựa và HLV của các lượt còn hiệu lực)")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public RaceResponse update(@PathVariable Long id, @Valid @RequestBody SaveRaceRequest request) {
        return raceService.update(id, request);
    }

    @Operation(summary = "Club Manager xoá giải chưa có lượt đăng ký")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public void delete(@PathVariable Long id) {
        raceService.delete(id);
    }

    @Operation(summary = "Bước 1: HLV kiểm tra ngựa có đủ điều kiện vào giải (trả về mọi lý do không đạt)")
    @GetMapping("/{id}/eligibility")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public RaceEligibilityResponse eligibility(@PathVariable Long id, @RequestParam Long horseId) {
        return raceEntryService.eligibility(id, horseId);
    }
}
