package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Bác sĩ đóng sự cố kèm ghi chú xử lý (đã khám, không cần khám...). */
public record CloseIncidentRequest(
        @NotBlank(message = "Vui lòng nhập ghi chú xử lý.") @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự.") String note
) {}
