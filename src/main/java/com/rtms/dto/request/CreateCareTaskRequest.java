package com.rtms.dto.request;

import com.rtms.entity.enums.CareTaskType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

/** Head Trainer/Vet thêm việc phụ (tắm, ngâm đá) cho ngựa (BR-26). */
public record CreateCareTaskRequest(
        @NotNull(message = "Vui lòng chọn ngựa.") Long horseId,
        @NotNull(message = "Vui lòng chọn loại việc.") CareTaskType taskType,
        @NotNull(message = "Vui lòng chọn ngày.") LocalDate taskDate,
        LocalTime dueTime,
        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.") String note
) {}
