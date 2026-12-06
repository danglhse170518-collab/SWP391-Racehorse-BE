package com.rtms.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Club Manager ghi phiếu kiểm kê một khu (BR-43). */
public record CreateStockCountRequest(
        @NotNull(message = "Vui lòng chọn khu.") Integer areaId,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note,
        @NotEmpty(message = "Phiếu kiểm kê phải có ít nhất một dòng.") List<@Valid StockCountItemRequest> items
) {}
