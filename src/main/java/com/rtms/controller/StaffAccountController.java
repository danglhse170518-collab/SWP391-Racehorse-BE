package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStaffRequest;
import com.rtms.dto.request.StaffStatusRequest;
import com.rtms.dto.request.UpdateStaffRequest;
import com.rtms.dto.response.StaffCredentialResponse;
import com.rtms.dto.response.StaffResponse;
import com.rtms.entity.enums.RoleCode;
import com.rtms.response.PageResponse;
import com.rtms.service.StaffAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "Tài khoản nhân viên")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/staff")
@PreAuthorize("hasRole('CLUB_MANAGER')")
@RequiredArgsConstructor
public class StaffAccountController {

    private final StaffAccountService staffService;

    @Operation(summary = "[Quản lý] Các vai trò có thể cấp cho nhân viên")
    @GetMapping("/roles")
    public List<Map<String, String>> roles() {
        return staffService.roles();
    }

    @Operation(summary = "[Quản lý] Danh sách tài khoản nhân viên (lọc theo vai trò, trạng thái, từ khoá)")
    @GetMapping
    public PageResponse<StaffResponse> list(@RequestParam(required = false) RoleCode role,
                                            @RequestParam(required = false) Boolean active,
                                            @RequestParam(required = false) String search,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "10") int size) {
        return staffService.list(role, active, search, page, size);
    }

    @Operation(summary = "[Quản lý] Xem một tài khoản nhân viên")
    @GetMapping("/{id}")
    public StaffResponse get(@PathVariable Long id) {
        return staffService.get(id);
    }

    @Operation(summary = "[Quản lý] Tạo tài khoản nhân viên và phân vai trò; trả về mật khẩu tạm (chỉ hiện một lần)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StaffCredentialResponse create(@AuthenticationPrincipal AuthUser manager,
                                          @Valid @RequestBody CreateStaffRequest request) {
        return staffService.create(manager, request);
    }

    @Operation(summary = "[Quản lý] Sửa thông tin / đổi vai trò nhân viên")
    @PutMapping("/{id}")
    public StaffResponse update(@AuthenticationPrincipal AuthUser manager, @PathVariable Long id,
                                @Valid @RequestBody UpdateStaffRequest request) {
        return staffService.update(manager, id, request);
    }

    @Operation(summary = "[Quản lý] Khoá hoặc mở khoá tài khoản nhân viên")
    @PatchMapping("/{id}/status")
    public StaffResponse setStatus(@AuthenticationPrincipal AuthUser manager, @PathVariable Long id,
                                   @Valid @RequestBody StaffStatusRequest request) {
        return staffService.setActive(manager, id, request.active());
    }

    @Operation(summary = "[Quản lý] Đặt lại mật khẩu tạm cho nhân viên (bắt đổi ở lần đăng nhập sau)")
    @PostMapping("/{id}/reset-password")
    public StaffCredentialResponse resetPassword(@AuthenticationPrincipal AuthUser manager, @PathVariable Long id) {
        return staffService.resetPassword(manager, id);
    }
}
