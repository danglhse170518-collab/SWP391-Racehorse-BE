package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Ngày ngựa đến: quản lý quét microchip và đối chiếu giấy tờ gốc + phả hệ (BR-07, BR-54). */
public record PapersCheckRequest(
        @NotBlank(message = "Vui lòng nhập số microchip quét được.")
        @Pattern(regexp = "^[0-9]{15}$", message = "Số microchip gồm đúng 15 chữ số.")
        String scannedMicrochipId,

        @NotNull(message = "Vui lòng xác nhận giấy tờ gốc và phả hệ có khớp hồ sơ không.")
        Boolean papersMatch
) {}
