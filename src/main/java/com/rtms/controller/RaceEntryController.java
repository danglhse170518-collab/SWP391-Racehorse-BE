package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.OwnerDecisionRequest;
import com.rtms.dto.request.RaceResultRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.RegisterRaceEntryRequest;
import com.rtms.dto.response.RaceEntryResponse;
import com.rtms.dto.response.RaceHistoryResponse;
import com.rtms.entity.enums.RaceEntryStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.RaceEntryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 05 - Đăng ký đua và kết quả")
@RestController
@RequiredArgsConstructor
public class RaceEntryController {

    private final RaceEntryService raceEntryService;

    @Operation(summary = "Bước 2: HLV phụ trách đăng ký ngựa vào giải; chủ ngựa nhận thông báo để duyệt")
    @PostMapping("/api/race-entries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public RaceEntryResponse register(@Valid @RequestBody RegisterRaceEntryRequest request,
                                      @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.register(request, user);
    }

    @Operation(summary = "Danh sách lượt đăng ký (chủ ngựa chỉ thấy ngựa của mình)")
    @GetMapping("/api/race-entries")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','HORSE_OWNER')")
    public PageResponse<RaceEntryResponse> search(@RequestParam(required = false) Long raceId,
                                                  @RequestParam(required = false) Long horseId,
                                                  @RequestParam(required = false) RaceEntryStatus status,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.search(raceId, horseId, status, page, size, user);
    }

    @Operation(summary = "Chi tiết lượt đăng ký (có hạn duyệt khi đang chờ chủ ngựa)")
    @GetMapping("/api/race-entries/{id}")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','HORSE_OWNER')")
    public RaceEntryResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.get(id, user);
    }

    @Operation(summary = "Bước 3: Chủ ngựa duyệt (trong 48 giờ); lệ phí ghi vào chi phí của ngựa")
    @PostMapping("/api/race-entries/{id}/approve")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public RaceEntryResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) OwnerDecisionRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.approve(id, request, user);
    }

    @Operation(summary = "Bước 3: Chủ ngựa từ chối, ghi chú tuỳ chọn")
    @PostMapping("/api/race-entries/{id}/decline")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public RaceEntryResponse decline(@PathVariable Long id, @Valid @RequestBody(required = false) OwnerDecisionRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.decline(id, request, user);
    }

    @Operation(summary = "HLV hoặc Club Manager huỷ lượt chưa đua, bắt buộc có lý do")
    @PostMapping("/api/race-entries/{id}/cancel")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public RaceEntryResponse cancel(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.cancel(id, request.reason(), user);
    }

    @Operation(summary = "Bước 4: Club Manager nhập hoặc sửa kết quả chính thức (hạng, thời gian, tiền thưởng)")
    @PutMapping("/api/race-entries/{id}/result")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public RaceEntryResponse enterResult(@PathVariable Long id, @Valid @RequestBody RaceResultRequest request,
                                         @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.enterResult(id, request, user);
    }

    @Operation(summary = "Lịch sử thành tích của ngựa: giải trước khi về trung tâm và kết quả ở trung tâm")
    @GetMapping("/api/horses/{horseId}/race-history")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HEAD_TRAINER','VETERINARIAN','HORSE_OWNER')")
    public RaceHistoryResponse history(@PathVariable Long horseId, @AuthenticationPrincipal AuthUser user) {
        return raceEntryService.history(horseId, user);
    }
}
