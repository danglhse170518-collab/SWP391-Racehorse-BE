package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.ContractRequests;
import com.rtms.dto.request.ReasonRequest;
import com.rtms.response.PageResponse;
import com.rtms.service.AdmissionContractService;
import com.rtms.service.AdmissionContractService.Summary;
import com.rtms.service.AdmissionContractService.View;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AdmissionContractController {
    private final AdmissionContractService service;

    @PostMapping("/admissions/{id}/contracts")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public View create(@PathVariable long id, @Valid @RequestBody ContractRequests.Save request,
                       @AuthenticationPrincipal AuthUser user) {
        return service.create(user, id, request);
    }

    @GetMapping("/admissions/{id}/contracts")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public ResponseEntity<View> forAdmission(@PathVariable long id, @AuthenticationPrincipal AuthUser user) {
        return service.getForAdmission(user, id).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/contracts/my")
    @PreAuthorize("hasRole('HORSE_OWNER')")
    public PageResponse<Summary> my(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @AuthenticationPrincipal AuthUser user) {
        return service.list(user, page, size);
    }

    @GetMapping("/contracts")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public PageResponse<Summary> list(@RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size,
                                      @AuthenticationPrincipal AuthUser user) {
        return service.list(user, page, size);
    }

    @GetMapping("/contracts/{id}")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public View get(@PathVariable long id, @AuthenticationPrincipal AuthUser user) {
        return service.get(user, id);
    }

    @PutMapping("/contracts/{id}")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public View update(@PathVariable long id, @Valid @RequestBody ContractRequests.Save request,
                       @AuthenticationPrincipal AuthUser user) {
        return service.update(user, id, request);
    }

    @PostMapping("/contracts/{id}/send")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public View send(@PathVariable long id, @AuthenticationPrincipal AuthUser user) {
        return service.send(user, id);
    }

    @PostMapping("/contracts/{id}/sign")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public View sign(@PathVariable long id, @Valid @RequestBody ContractRequests.Sign request,
                     @AuthenticationPrincipal AuthUser user) {
        return service.sign(user, id, request);
    }

    @PostMapping("/contracts/{id}/request-revision")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public View requestRevision(@PathVariable long id, @Valid @RequestBody ContractRequests.Revision request,
                                @AuthenticationPrincipal AuthUser user) {
        return service.requestRevision(user, id, request);
    }

    @PostMapping("/contracts/{id}/cancel")
    @PreAuthorize("hasRole('CLUB_MANAGER')")
    public View cancel(@PathVariable long id, @Valid @RequestBody ReasonRequest request,
                       @AuthenticationPrincipal AuthUser user) {
        return service.cancel(user, id, request.reason());
    }

    @GetMapping("/contracts/{id}/pdf")
    @PreAuthorize("hasAnyRole('HORSE_OWNER','CLUB_MANAGER')")
    public ResponseEntity<byte[]> pdf(@PathVariable long id, @RequestParam(required = false) Integer version,
                                      @AuthenticationPrincipal AuthUser user) {
        var file = service.pdf(user, id, version);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("hop-dong-" + id + "-v" + file.version() + ".pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("X-Content-SHA256", file.hash())
                .body(file.content());
    }
}
