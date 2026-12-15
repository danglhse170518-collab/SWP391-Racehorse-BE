package com.rtms.dto.request;

import com.rtms.entity.enums.ServicePackage;
import jakarta.validation.constraints.NotNull;

/** Chủ ngựa chọn gói cho ngựa vừa được nhận rồi thanh toán tháng đầu. */
public record ChooseAdmissionPackageRequest(@NotNull(message = "Vui lòng chọn gói.") ServicePackage servicePackage) {}
