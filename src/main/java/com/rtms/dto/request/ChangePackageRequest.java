package com.rtms.dto.request;

import com.rtms.entity.enums.ServicePackage;
import jakarta.validation.constraints.NotNull;

/** Club Manager đổi gói dịch vụ của ngựa. */
public record ChangePackageRequest(@NotNull(message = "Vui lòng chọn gói.") ServicePackage servicePackage) {}
