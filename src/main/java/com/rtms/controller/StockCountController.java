package com.rtms.controller;

import com.rtms.config.security.AuthUser;
import com.rtms.dto.request.CreateStockCountRequest;
import com.rtms.dto.response.StockCountResponse;
import com.rtms.response.PageResponse;
import com.rtms.service.StockCountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Flow 04 - Kiểm kê")
@RestController
@RequestMapping("/api/stock-counts")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLUB_MANAGER')")
public class StockCountController {

    private final StockCountService stockCountService;

    @Operation(summary = "Ghi phiếu kiểm kê một khu; chênh lệch phải có lý do")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StockCountResponse create(@Valid @RequestBody CreateStockCountRequest request,
                                     @AuthenticationPrincipal AuthUser user) {
        return stockCountService.create(request, user);
    }

    @Operation(summary = "Danh sách phiếu kiểm kê")
    @GetMapping
    public PageResponse<StockCountResponse> list(@RequestParam(required = false) Integer areaId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return stockCountService.list(areaId, page, size);
    }

    @Operation(summary = "Chi tiết phiếu kiểm kê")
    @GetMapping("/{id}")
    public StockCountResponse get(@PathVariable Long id) {
        return stockCountService.get(id);
    }
}
