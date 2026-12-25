package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CommitmentConfirmation;
import com.rtms.dto.request.AssignStaffRequest;
import com.rtms.dto.request.SaveHorseRequest;
import com.rtms.dto.request.AdmitRequest;
import com.rtms.dto.request.CancelAdmissionRequest;
import com.rtms.dto.request.ScheduleArrivalRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.dto.response.HorseDocumentResponse;
import com.rtms.dto.response.HorseResponse;
import com.rtms.dto.response.HorseMedicalHistoryResponse;
import com.rtms.entity.enums.HealthStatus;
import com.rtms.entity.enums.DocumentType;
import com.rtms.entity.enums.HorseRegistrationStatus;
import com.rtms.entity.enums.LifeStatus;
import com.rtms.response.PageResponse;
import com.rtms.service.HorseService;
import com.rtms.service.ResponsibleStaffService;
import com.rtms.repository.UserRepository;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/horses")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class HorseController {

    private final HorseService service;
    private final ResponsibleStaffService responsibleStaff;
    private final UserRepository users;

    @GetMapping
    public PageResponse<HorseResponse> list(@AuthenticationPrincipal AuthUser user,
                                            @RequestParam(required = false) String search,
                                            @RequestParam(required = false) LifeStatus status,
                                            @RequestParam(required = false) HealthStatus healthStatus,
                                            @RequestParam(required = false) HorseRegistrationStatus registrationStatus,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.list(user, search, status, registrationStatus, healthStatus, page, size);
    }

    @GetMapping("/{id}")
    public HorseResponse get(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.get(id, user);
    }

    @GetMapping("/{id}/medical-history")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER','VETERINARIAN','HEAD_TRAINER')")
    public PageResponse<HorseMedicalHistoryResponse> medicalHistory(
            @PathVariable Long id, @AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "false") boolean weightsOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.medicalHistory(id, user, weightsOnly, page, size);
    }

    @GetMapping("/{id}/medication-doses")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER','VETERINARIAN','HEAD_TRAINER')")
    public java.util.List<com.rtms.dto.response.MedicationDoseResponse> medicationDoses(
            @PathVariable Long id, @RequestParam Long prescriptionId, @AuthenticationPrincipal AuthUser user) {
        return service.medicationDoses(id, prescriptionId, user);
    }

    @GetMapping("/available-stalls")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public List<HorseService.AvailableStall> availableStalls(@AuthenticationPrincipal AuthUser user) {
        return service.availableStalls(user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER')")
    public HorseResponse create(@Valid @RequestBody SaveHorseRequest request,
                                @AuthenticationPrincipal AuthUser user) {
        return service.create(request, user);
    }

    @PutMapping("/{id}/responsible-staff")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseResponse assignStaff(@PathVariable Long id, @RequestBody AssignStaffRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        var horse = responsibleStaff.change(id, request.trainerId(), request.vetId(), users.getReferenceById(user.id()));
        return HorseResponse.from(horse);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER')")
    public HorseResponse update(@PathVariable Long id,
                                @Valid @RequestBody SaveHorseRequest request,
                                @AuthenticationPrincipal AuthUser user) {
        return service.update(id, request, user);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public HorseResponse submit(@PathVariable Long id, @AuthenticationPrincipal AuthUser user,
                                @RequestBody(required = false) CommitmentConfirmation confirmation) {
        return service.submit(id, user, confirmation);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public HorseResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelAdmissionRequest request,
                                @AuthenticationPrincipal AuthUser user) {
        return service.cancel(id, request == null ? null : request.reason(), user);
    }

    @GetMapping("/{id}/review")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER')")
    public ResponseEntity<AdmissionResponse> review(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.review(id, user).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/approve-dossier")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public AdmissionResponse approveDossier(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.approveDossier(id, user);
    }

    @PostMapping("/{id}/refer-to-vet")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseResponse referToVet(@PathVariable Long id, @Valid @RequestBody ScheduleArrivalRequest request,
                                    @AuthenticationPrincipal AuthUser user) {
        return service.referToVet(id, request, user);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseResponse approve(@PathVariable Long id,
                                 @Valid @RequestBody AdmitRequest request,
                                 @AuthenticationPrincipal AuthUser user) {
        return service.approveWithStaff(id, request, user);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public HorseResponse reject(@PathVariable Long id,
                                @Valid @RequestBody RejectHorseRequest request,
                                @AuthenticationPrincipal AuthUser user) {
        return service.reject(id, request.reason(), user);
    }

    public record RejectHorseRequest(@NotBlank(message = "Vui lòng nhập lý do từ chối.") @Size(max = 500) String reason) {
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER')")
    public void delete(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        service.delete(id, user);
    }

    @PutMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HorseResponse photo(@PathVariable Long id,
                               @RequestPart MultipartFile file,
                               @AuthenticationPrincipal AuthUser user) {
        return service.photo(id, user, file);
    }

    @DeleteMapping("/{id}/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhoto(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        service.deletePhoto(id, user);
    }

    @GetMapping("/{id}/documents")
    @PreAuthorize("hasAnyRole('CLUB_MANAGER','HORSE_OWNER','VETERINARIAN')")
    public List<HorseDocumentResponse> documents(@PathVariable Long id, @AuthenticationPrincipal AuthUser user) {
        return service.documents(id, user);
    }

    @GetMapping("/{id}/documents/{documentId}/file")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER','VETERINARIAN')")
    public ResponseEntity<org.springframework.core.io.Resource> documentFile(
            @PathVariable Long id, @PathVariable Long documentId, @AuthenticationPrincipal AuthUser user) {
        var file = service.documentFile(id, documentId, user);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(org.springframework.http.CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename(
                                file.fileName() == null || file.fileName().isBlank() ? "document" : file.fileName(),
                                java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(file.resource());
    }

    @PostMapping(value = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public HorseDocumentResponse upload(@PathVariable Long id,
                                        @RequestParam DocumentType docType,
                                        @RequestPart MultipartFile file,
                                        @AuthenticationPrincipal AuthUser user) {
        return service.document(id, null, docType, file, user);
    }

    @PutMapping(value = "/{id}/documents/{documentId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public HorseDocumentResponse replace(@PathVariable Long id,
                                         @PathVariable Long documentId,
                                         @RequestParam DocumentType docType,
                                         @RequestPart MultipartFile file,
                                         @AuthenticationPrincipal AuthUser user) {
        return service.document(id, documentId, docType, file, user);
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable Long id,
                               @PathVariable Long documentId,
                               @AuthenticationPrincipal AuthUser user) {
        service.deleteDocument(id, documentId, user);
    }
}
