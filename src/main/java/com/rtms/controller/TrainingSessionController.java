package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CompleteSessionRequest;
import com.rtms.dto.request.EvaluateSessionRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.SaveTrainingSessionRequest;
import com.rtms.dto.response.GroomOptionResponse;
import com.rtms.dto.response.TrainingSessionResponse;
import com.rtms.service.TrainingEvaluationVideoService;
import com.rtms.service.TrainingSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Flow 02 - Buổi tập")
@RestController
@RequiredArgsConstructor
public class TrainingSessionController {

    private final TrainingSessionService sessionService;
    private final TrainingEvaluationVideoService evaluationVideos;

    @Operation(summary = "Thêm buổi tập vào giáo án (kiểm tra ngày, cự ly, giới hạn ngày/nghỉ 48h/tải tuần/tuổi); lệch giáo án mẫu thì trả warnings")
    @PostMapping("/api/training-plans/{planId}/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public TrainingSessionResponse create(@PathVariable Long planId, @Valid @RequestBody SaveTrainingSessionRequest request,
                                          @AuthenticationPrincipal AuthUser user) {
        return sessionService.create(planId, request, user);
    }

    @Operation(summary = "Bảng lịch tập trong ngày (mặc định hôm nay); Groom chỉ thấy ngựa mình chăm")
    @GetMapping("/api/training-sessions")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER','GROOM')")
    public List<TrainingSessionResponse> board(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                               @AuthenticationPrincipal AuthUser user) {
        return sessionService.board(date, user);
    }

    @Operation(summary = "Xem trước Groom sẽ được giao cho ngựa vào một ngày khi xếp buổi tập",
            description = "Dùng đúng quy tắc lúc lưu lịch: Groom trực thay nếu có, nếu không là Groom chính. groom null khi chưa có "
                    + "người chăm đang hoạt động. Chỉ xem trước, không giữ chỗ; kết quả lúc lưu là kết quả cuối.")
    @GetMapping("/api/training-sessions/assignee-preview")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public com.rtms.dto.response.AssigneePreviewResponse assigneePreview(
            @RequestParam Long horseId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal AuthUser user) {
        return sessionService.previewAssignee(horseId, date, user);
    }

    @Operation(summary = "Danh sách Groom đang hoạt động để chọn khi giao việc (id, họ tên)")
    @GetMapping("/api/training-sessions/grooms")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public List<GroomOptionResponse> grooms() {
        return sessionService.listGrooms();
    }

    @Operation(summary = "Chi tiết một buổi tập")
    @GetMapping("/api/training-sessions/{id}")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','VETERINARIAN','CLUB_MANAGER','GROOM','HORSE_OWNER')")
    public TrainingSessionResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return sessionService.get(id, user);
    }

    @Operation(summary = "Dời hoặc sửa buổi tập còn ở trạng thái Đã lên lịch (áp dụng lại các giới hạn)")
    @PutMapping("/api/training-sessions/{id}")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','CLUB_MANAGER')")
    public TrainingSessionResponse update(@PathVariable Long id, @Valid @RequestBody SaveTrainingSessionRequest request,
                                          @AuthenticationPrincipal AuthUser user) {
        return sessionService.update(id, request, user);
    }

    @Operation(summary = "Huỷ buổi tập kèm lý do")
    @PostMapping("/api/training-sessions/{id}/cancel")
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingSessionResponse cancel(@PathVariable Long id, @Valid @RequestBody ReasonRequest request,
                                          @AuthenticationPrincipal AuthUser user) {
        return sessionService.cancel(id, request.reason(), user);
    }

    @Operation(summary = "Bắt đầu buổi tập vào ngày đã lên lịch")
    @PostMapping("/api/training-sessions/{id}/start")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','GROOM')")
    public TrainingSessionResponse start(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return sessionService.start(id, user);
    }

    @Operation(summary = "Đánh dấu buổi tập đã tập xong (Head Trainer phụ trách hoặc Groom được giao; không trước ngày tập)",
            description = "Chỉ nhận buổi đang thực hiện (IN_PROGRESS): Đã lên lịch -> 409 SESSION_NOT_STARTED, Đã tập -> 409 SESSION_ALREADY_COMPLETED, trạng thái khác -> 409 SESSION_NOT_IN_PROGRESS. "
                    + "Body JSON tùy chọn {\"completionNote\": \"...\", \"runId\": \"uuid\", \"savedDistanceM\": 900} (ghi chú tối đa 1000 ký tự, vượt thì 400); gọi không body vẫn được. "
                    + "runId và savedDistanceM là cặp tùy chọn. Lượt khác buổi trả 404, lượt đã thay đổi trả 409 SIMULATION_RUN_CHANGED. "
                    + "Dù không gửi cặp này, BE kiểm tra cự ly tại mốc cuối đã lưu. Lượt chưa đủ cự ly cần completionNote, thiếu trả 400 COMPLETION_NOTE_REQUIRED. "
                    + "Người xác nhận lấy từ tài khoản đăng nhập. Ghi chú và người xác nhận không trả cho chủ ngựa.")
    @PostMapping("/api/training-sessions/{id}/complete")
    @PreAuthorize("hasAnyRole('HEAD_TRAINER','GROOM')")
    public TrainingSessionResponse complete(@PathVariable Long id, @AuthenticationPrincipal AuthUser user,
                                            @Valid @RequestBody(required = false) CompleteSessionRequest request) {
        return sessionService.complete(id, user, request);
    }

    @Operation(summary = "Head Trainer đánh giá buổi tập trong 48 giờ: điểm 1-5, nhận xét, link video (JSON)")
    @PostMapping(value = "/api/training-sessions/{id}/evaluate", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingSessionResponse evaluate(@PathVariable Long id, @Valid @RequestBody EvaluateSessionRequest request,
                                            @AuthenticationPrincipal AuthUser user) {
        return sessionService.evaluate(id, request, user);
    }

    @Operation(summary = "Head Trainer đánh giá buổi tập kèm 1-10 file video MP4/WebM/MOV (multipart: rating, comment, videos)")
    @PostMapping(value = "/api/training-sessions/{id}/evaluate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('HEAD_TRAINER')")
    public TrainingSessionResponse evaluateWithVideos(@PathVariable Long id,
                                                      @RequestParam(value = "rating", required = false) Integer rating,
                                                      @RequestParam(value = "comment", required = false) String comment,
                                                      @RequestPart(value = "videos", required = false) List<MultipartFile> videos,
                                                      @AuthenticationPrincipal AuthUser user) {
        return evaluationVideos.evaluate(id, rating, comment, videos, user);
    }
}
