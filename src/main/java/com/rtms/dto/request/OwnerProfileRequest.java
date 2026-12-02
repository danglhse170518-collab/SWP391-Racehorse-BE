package com.rtms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cần địa chỉ và ít nhất một trong hai: CCCD hoặc mã số thuế. */
public record OwnerProfileRequest(
        @NotBlank(message = "Vui lòng nhập địa chỉ.")
        @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự.")
        String address,

        @Pattern(regexp = "^$|^[0-9]{12}$", message = "Số CCCD gồm 12 chữ số.")
        String citizenId,

        @Pattern(regexp = "^$|^[0-9]{10}(-[0-9]{3})?$", message = "Mã số thuế gồm 10 chữ số (hoặc 10 số kèm -xxx).")
        String taxCode
) {}
