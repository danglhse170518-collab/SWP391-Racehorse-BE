package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CloseIncidentRequest;
import com.rtms.dto.request.HorseConditionReportRequest;
import com.rtms.dto.response.IncidentResponse;
import com.rtms.dto.response.NotificationResponse;
import com.rtms.entity.enums.IncidentStatus;
import com.rtms.entity.enums.IncidentType;
import com.rtms.response.PageResponse;
import com.rtms.service.IncidentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Flow 04 - Sự cố chuồng trại")
@RestController
@RequestMapping("/api/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private final IncidentService service;

    @Operation(summary = "Groom báo sự cố: horseId, incidentType, description, photos (1-5 ảnh JPG/PNG, mỗi ảnh tối đa 5 MB)")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('GROOM')")
    public IncidentResponse report(@AuthenticationPrincipal AuthUser user, @RequestParam Long horseId,
                                   @RequestParam IncidentType incidentType,
                                   @RequestParam(required = false) String description,
                                   @RequestPart("photos") List<MultipartFile> photos) {
        return service.report(user, horseId, incidentType, description, photos);
    }

    @Operation(summary = "Groom gửi tình trạng ngựa cho bác sĩ, không cần ảnh")
    @PostMapping("/condition-reports")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('GROOM')")
    public IncidentResponse reportCondition(@AuthenticationPrincipal AuthUser user,
                                            @Valid @RequestBody HorseConditionReportRequest request) {
        return service.reportCondition(user, request);
    }

    @Operation(summary = "Thông báo chưa đọc về báo cáo và kết quả khám của người đang đăng nhập")
    @GetMapping("/notifications")
    @PreAuthorize("hasAnyRole('VETERINARIAN','GROOM')")
    public PageResponse<NotificationResponse> notifications(@AuthenticationPrincipal AuthUser user,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "10") int size) {
        return service.unread(user, page, size);
    }

    @Operation(summary = "Hộp thư sự cố: chưa xong và khẩn trước (Groom chỉ thấy ngựa mình chăm hoặc mình báo)")
    @GetMapping
    @PreAuthorize("hasAnyRole('VETERINARIAN','CLUB_MANAGER','HEAD_TRAINER','GROOM')")
    public PageResponse<IncidentResponse> list(@AuthenticationPrincipal AuthUser user,
                                               @RequestParam(required = false) IncidentStatus status,
                                               @RequestParam(required = false) Long horseId,
                                               @RequestParam(required = false) Boolean urgent,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return service.list(user, status, horseId, urgent, page, size);
    }

    @GetMapping("/trainer-alerts")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public PageResponse<IncidentResponse> trainerAlerts(@AuthenticationPrincipal AuthUser user,
                                                       @RequestParam(required = false) IncidentStatus status,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        return service.trainerAlerts(user, status, page, size);
    }

    @GetMapping("/reportable-horses")
    @PreAuthorize("hasRole('GROOM')")
    public List<IncidentService.ReportableHorse> horses(@AuthenticationPrincipal AuthUser user) {
        return service.reportableHorses(user.id());
    }

    @Operation(summary = "Chi tiết sự cố kèm ảnh")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('VETERINARIAN','CLUB_MANAGER','HEAD_TRAINER','GROOM')")
    public IncidentResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return service.get(user, id);
    }

    @Operation(summary = "Bác sĩ nhận xử lý sự cố")
    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public IncidentResponse acknowledge(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return service.acknowledge(user, id);
    }

    @Operation(summary = "Bác sĩ đóng sự cố kèm ghi chú xử lý")
    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public IncidentResponse close(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                  @Valid @RequestBody CloseIncidentRequest request) {
        return service.close(user, id, request.note());
    }
}
