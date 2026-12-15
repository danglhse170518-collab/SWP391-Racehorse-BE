package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStaffAccountRequest;
import com.rtms.dto.request.DeactivateAccountRequest;
import com.rtms.dto.request.UpdateStaffAccountRequest;
import com.rtms.dto.response.CreatedStaffAccountResponse;
import com.rtms.dto.response.HandoverPreviewResponse;
import com.rtms.dto.response.StaffAccountResponse;
import com.rtms.entity.enums.RoleCode;
import com.rtms.response.PageResponse;
import com.rtms.dto.response.StaffWorkloadResponse;
import com.rtms.service.ResponsibleStaffService;
import com.rtms.service.StaffAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Tag(name = "Quản lý tài khoản nhân viên")
@RestController
@RequestMapping("/api/staff-accounts")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLUB_MANAGER')")
public class StaffAccountController {

    private final StaffAccountService service;
    private final ResponsibleStaffService responsibleStaff;

    @Operation(summary = "Danh sách tài khoản (lọc theo vai trò, trạng thái, tìm theo tên, email, số điện thoại)")
    @GetMapping
    public PageResponse<StaffAccountResponse> search(@RequestParam(required = false) RoleCode role,
                                                     @RequestParam(required = false) Boolean active,
                                                     @RequestParam(required = false) String q,
                                                     @Parameter(description = "managers: quản lý; staff: HLV, bác sĩ, Groom; owners: chủ ngựa")
                                                     @RequestParam(required = false) String group,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return service.search(role, active, q, group, page, size);
    }

    @Operation(summary = "Số ngựa đang phụ trách của từng HLV và bác sĩ, ít nhất trước (gợi ý khi nhận ngựa, BR-57)")
    @GetMapping("/workload")
    public StaffWorkloadResponse workload() {
        return responsibleStaff.workload();
    }

    @Operation(summary = "Các vai trò có thể cấp khi tạo tài khoản (trừ chủ ngựa)")
    @GetMapping("/roles")
    public List<Map<String, String>> roles() {
        return service.creatableRoles();
    }

    @Operation(summary = "Chi tiết tài khoản")
    @GetMapping("/{id}")
    public StaffAccountResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @Operation(summary = "Tạo tài khoản nhân viên; trả về mật khẩu tạm (chỉ hiện một lần, phải đổi khi đăng nhập lần đầu)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedStaffAccountResponse create(@AuthenticationPrincipal AuthUser user,
                                              @Valid @RequestBody CreateStaffAccountRequest request) {
        return service.create(request, user);
    }

    @Operation(summary = "Sửa thông tin nhân viên (không đổi vai trò; không áp dụng cho chủ ngựa)")
    @PutMapping("/{id}")
    public StaffAccountResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                       @Valid @RequestBody UpdateStaffAccountRequest request) {
        return service.update(id, request, user);
    }

    @Operation(summary = "Đặt lại mật khẩu tạm, mở khoá đăng nhập và huỷ mọi phiên đang dùng")
    @PostMapping("/{id}/reset-password")
    public CreatedStaffAccountResponse resetPassword(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return service.resetPassword(id, user);
    }

    @Operation(summary = "Xem trước việc cần bàn giao và người nhận hợp lệ trước khi vô hiệu hoá")
    @GetMapping("/{id}/handover")
    public HandoverPreviewResponse handover(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return service.handoverPreview(id, user);
    }

    @Operation(summary = "Vô hiệu hoá tài khoản, bàn giao việc đang phụ trách cho handoverToUserId")
    @PostMapping("/{id}/deactivate")
    public StaffAccountResponse deactivate(@AuthenticationPrincipal AuthUser user, @PathVariable Long id,
                                           @RequestBody(required = false) DeactivateAccountRequest request) {
        return service.deactivate(id, request == null ? null : request.handoverToUserId(), user);
    }

    @Operation(summary = "Kích hoạt lại tài khoản (việc đã bàn giao không tự quay về)")
    @PostMapping("/{id}/reactivate")
    public StaffAccountResponse reactivate(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return service.reactivate(id, user);
    }
}
