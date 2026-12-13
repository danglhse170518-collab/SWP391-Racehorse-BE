package com.rtms.dto.request;

import com.rtms.entity.enums.IncidentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Quan sát của Groom trước khi bác sĩ khám. Cho phép gửi ngay khi chưa có ảnh. */
public record HorseConditionReportRequest(
        @NotNull @Positive Long horseId,
        IncidentType incidentType,
        @NotBlank(message = "Vui lòng mô tả tình trạng ngựa.")
        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự.") String description
) {}
