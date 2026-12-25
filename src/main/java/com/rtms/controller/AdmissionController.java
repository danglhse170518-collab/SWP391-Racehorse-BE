package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CommitmentConfirmation;
import com.rtms.dto.request.UpdateCommitmentRequest;
import com.rtms.service.AdmissionCommitmentService;
import com.rtms.dto.request.AssignAdmissionVetRequest;
import com.rtms.dto.request.AdmissionExamRequest;
import com.rtms.dto.request.AdmitRequest;
import com.rtms.dto.request.DossierRequest;
import com.rtms.dto.request.PapersCheckRequest;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.AdmissionCommitment;
import com.rtms.entity.enums.AdmissionStatus;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.ExamQueueStage;
import com.rtms.response.PageResponse;
import com.rtms.service.AdmissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Main-flow 01: hồ sơ nhập chuồng ngựa. */
@Tag(name = "Hồ sơ nhập chuồng (Flow 01)")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/admissions")
@RequiredArgsConstructor
public class AdmissionController {

    private final AdmissionService admissionService;
    private final AdmissionCommitmentService commitments;

    // ---------------------------------------------------------------- Chủ ngựa

    @Operation(summary = "[Chủ ngựa] Tạo hồ sơ ngựa (Nháp)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody DossierRequest request) {
        return admissionService.createDossier(me, request);
    }

    @Operation(summary = "[Chủ ngựa] Sửa hồ sơ khi đang Nháp hoặc Bị trả lại")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @Valid @RequestBody DossierRequest request) {
        return admissionService.updateDossier(me, id, request);
    }

    @Operation(summary = "[Chủ ngựa] Tải lên ảnh giấy tờ (PDF, JPG, PNG, tối đa 10 MB)")
    @PostMapping(value = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse upload(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @RequestParam(defaultValue = "OTHER") DocumentType docType,
                                    @RequestPart("file") MultipartFile file) {
        return admissionService.uploadDocument(me, id, docType, file);
    }

    @Operation(summary = "[Chủ ngựa] Xoá một file giấy tờ")
    @DeleteMapping("/{id}/documents/{docId}")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse deleteDocument(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                            @PathVariable Long docId) {
        return admissionService.deleteDocument(me, id, docId);
    }

    @Operation(summary = "Xem cam kết đang áp dụng")
    @GetMapping("/commitment")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public AdmissionCommitment commitment() {
        return commitments.current();
    }

    @Operation(summary = "[Quản lý] Cập nhật và áp dụng cam kết cho lần nộp tiếp theo")
    @PutMapping("/commitment")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionCommitment publish(@AuthenticationPrincipal AuthUser me,
                                       @Valid @RequestBody UpdateCommitmentRequest request) {
        return commitments.publish(me, request);
    }

    @Operation(summary = "Xem nội dung cam kết đã xác nhận khi nộp hồ sơ")
    @GetMapping("/{id}/commitment")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public AdmissionCommitment confirmed(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return admissionService.confirmedCommitment(me, id);
    }

    @Operation(summary = "[Chủ ngựa] Xác nhận cam kết và nộp hồ sơ")
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse submit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @RequestBody(required = false) CommitmentConfirmation confirmation) {
        return admissionService.submit(me, id, confirmation);
    }

    @Operation(summary = "[Chủ ngựa] Danh sách hồ sơ của tôi")
    @GetMapping("/my")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public List<AdmissionResponse> my(@AuthenticationPrincipal AuthUser me) {
        return admissionService.myDossiers(me);
    }

    @Operation(summary = "[Chủ ngựa] Gửi lý do xin đổi lịch khám nhập chuồng")
    @PostMapping("/{id}/reschedule-request")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse requestReschedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                               @Valid @RequestBody ReasonRequest request) {
        return admissionService.requestReschedule(me, id, request.reason());
    }

    // ---------------------------------------------------------------- Xem chung

    @Operation(summary = "Chi tiết hồ sơ (chủ ngựa của hồ sơ, quản lý, bác sĩ thú y)")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER','VETERINARIAN')")
    public AdmissionResponse get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return admissionService.get(me, id);
    }

    @Operation(summary = "Tải / xem file giấy tờ")
    @GetMapping("/{id}/documents/{docId}/file")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER','VETERINARIAN')")
    public ResponseEntity<Resource> file(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                         @PathVariable Long docId) {
        AdmissionService.DocumentFile f = admissionService.documentFile(me, id, docId);
        boolean knownType = f.contentType() != null && !f.contentType().isBlank();
        return ResponseEntity.ok()
                .contentType(knownType ? MediaType.parseMediaType(f.contentType()) : MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, (knownType ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename(f.fileName() == null || f.fileName().isBlank() ? "document" : f.fileName(),
                                StandardCharsets.UTF_8).build().toString())
                .body(f.resource());
    }

    // ---------------------------------------------------------------- Quản lý câu lạc bộ

    @Operation(summary = "[Quản lý] Hàng chờ duyệt (mặc định: Đã nộp + Đã hẹn ngày đến)")
    @GetMapping
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PageResponse<AdmissionResponse> queue(@RequestParam(required = false) List<AdmissionStatus> status,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return admissionService.queue(status, page, size);
    }

    @Operation(summary = "[Quản lý] Xác nhận đã đọc và duyệt hồ sơ trước khi hẹn khám")
    @PostMapping("/{id}/approve-dossier")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse approveDossier(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return admissionService.approveDossier(me, id);
    }

    @Operation(summary = "[Quản lý] Trả hồ sơ cho chủ ngựa bổ sung, kèm lý do")
    @PostMapping("/{id}/return")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse returnDossier(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                           @Valid @RequestBody ReasonRequest request) {
        return admissionService.returnDossier(me, id, request.reason());
    }

    @Operation(summary = "[Quản lý] Hẹn ngày ngựa đến")
    @PostMapping("/{id}/schedule")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse schedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                      @Valid @RequestBody ScheduleArrivalRequest request) {
        return admissionService.scheduleArrival(me, id, request.arrivalDate(), request.skipReason(), request.stallId(),
                request.shiftType(), request.vetId());
    }

    @Operation(summary = "[Quản lý] Hẹn lại hoặc chấp thuận yêu cầu đổi lịch của chủ ngựa")
    @PostMapping("/{id}/reschedule")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse reschedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                        @Valid @RequestBody ScheduleArrivalRequest request) {
        return admissionService.reschedule(me, id, request.arrivalDate(), request.shiftType(), request.vetId());
    }

    @Operation(summary = "[Quản lý] Từ chối yêu cầu đổi lịch và giữ buổi hẹn hiện tại")
    @PostMapping("/{id}/reschedule-request/decline")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse declineReschedule(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                               @Valid @RequestBody ReasonRequest request) {
        return admissionService.declineReschedule(me, id, request.reason());
    }

    @Operation(summary = "[Quản lý] Nhận hồ sơ nhưng chưa có ô chuồng / thiếu nhân sự: đưa vào hàng chờ (BR-56)")
    @PostMapping("/{id}/wait")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse waitInQueue(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                         @Valid @RequestBody com.rtms.dto.request.WaitQueueRequest request) {
        return admissionService.waitInQueue(me, id, request.queueReason());
    }

    @Operation(summary = "[Quản lý] Hàng chờ ô chuồng theo thứ tự vào hàng")
    @GetMapping("/waiting")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<AdmissionResponse> waiting() {
        return admissionService.waitingQueue();
    }

    @Operation(summary = "[Chủ ngựa / Quản lý] Chủ ngựa chỉ được hủy hồ sơ nháp hoặc bị trả lại")
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public AdmissionResponse cancel(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @Valid @RequestBody(required = false) com.rtms.dto.request.CancelAdmissionRequest request) {
        return admissionService.cancel(me, id, request == null ? null : request.reason());
    }

    @Operation(summary = "[Chủ ngựa] Đường dẫn cũ, trả 409 vì hồ sơ đang chờ chỉ có quyền xem")
    @PostMapping("/{id}/stay-in-queue")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse stayInQueue(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return admissionService.stayInQueue(me, id);
    }

    @Operation(summary = "[Quản lý] Duyệt giấy tờ gốc và chuyển cho bác sĩ khám từ ngày hẹn")
    @PostMapping("/{id}/papers-check")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse papersCheck(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                         @Valid @RequestBody PapersCheckRequest request) {
        return admissionService.checkPapers(me, id, request);
    }

    @Operation(summary = "[Quản lý] Nhận ngựa, xếp ô chuồng và gán HLV, bác sĩ phụ trách (để trống = người ít ngựa nhất)")
    @PostMapping("/{id}/admit")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse admit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                   @Valid @RequestBody AdmitRequest request) {
        return admissionService.admit(me, id, request.stallId(), request.trainerId(), request.vetId());
    }

    @Operation(summary = "[Quản lý] Từ chối hồ sơ, kèm lý do")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse reject(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                    @Valid @RequestBody ReasonRequest request) {
        return admissionService.reject(me, id, request.reason());
    }

    // ---------------------------------------------------------------- Bác sĩ thú y

    @Operation(summary = "[Quản lý] Đổi bác sĩ khám nhập chuồng trước khi ghi kết quả")
    @PutMapping("/{id}/assigned-vet")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse assignVet(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                       @Valid @RequestBody AssignAdmissionVetRequest request) {
        return admissionService.changeVet(me, id, request.vetId());
    }

    @Operation(summary = "[Bác sĩ thú y] Hồ sơ được giao đang chờ khám hoặc chờ kết luận")
    @GetMapping("/exam-queue")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public PageResponse<AdmissionResponse> examQueue(@AuthenticationPrincipal AuthUser me,
                                                     @RequestParam(required = false) ExamQueueStage stage,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return admissionService.examQueue(me, stage, page, size);
    }

    @Operation(summary = "[Bác sĩ thú y] Ghi kết quả khám nhập chuồng")
    @PostMapping("/{id}/exam")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public AdmissionResponse exam(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                  @Valid @RequestBody AdmissionExamRequest request) {
        return admissionService.recordExam(me, id, request);
    }

    public record ExamDecision(@jakarta.validation.constraints.NotNull Boolean approvedForAdmission) {}

    @PostMapping("/{id}/exam-decision")
    @PreAuthorize("hasRole('VETERINARIAN')")
    public AdmissionResponse decideExam(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                                        @Valid @RequestBody ExamDecision request) {
        return admissionService.decideExam(me, id, request.approvedForAdmission());
    }
}
