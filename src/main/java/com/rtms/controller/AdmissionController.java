package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.DossierRequest;
import com.rtms.dto.response.AdmissionResponse;
import com.rtms.entity.enums.DocumentType;
import com.rtms.service.AdmissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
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

/** Main-flow 01 – phía chủ ngựa: tạo, sửa, tải giấy tờ, nộp hồ sơ. Người làm: BE2. */
@Tag(name = "Flow 01 – Hồ sơ nhập chuồng (chủ ngựa)")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/admissions")
@RequiredArgsConstructor
public class AdmissionController {

    private final AdmissionService admissionService;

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

    @Operation(summary = "[Chủ ngựa] Nộp hồ sơ để câu lạc bộ duyệt")
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public AdmissionResponse submit(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return admissionService.submit(me, id);
    }

    @Operation(summary = "[Chủ ngựa] Danh sách hồ sơ của tôi")
    @GetMapping("/my")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public List<AdmissionResponse> my(@AuthenticationPrincipal AuthUser me) {
        return admissionService.myDossiers(me);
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
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(f.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(f.resource());
    }
}
