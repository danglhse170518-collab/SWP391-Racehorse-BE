package com.rtms.dto.request;

import jakarta.validation.constraints.NotNull;

/** active = false để khoá (vô hiệu hoá) tài khoản, true để mở lại. */
public record StaffStatusRequest(
        @NotNull(message = "Vui lòng chọn trạng thái.")
        Boolean active
) {}
