package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Kết quả đối chiếu giấy tờ gốc và quét microchip vào ngày ngựa đến. */
public record PapersCheckRequest(
        @NotBlank(message = "Vui lòng nhập số microchip quét được.")
        @Pattern(regexp = "^[0-9]{15}$", message = "Số microchip gồm đúng 15 chữ số.")
        String scannedMicrochipId,

        @NotNull(message = "Vui lòng xác nhận giấy tờ gốc có khớp với hồ sơ không.")
        Boolean papersMatch
) {}
