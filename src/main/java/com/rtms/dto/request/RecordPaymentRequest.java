package com.rtms.dto.request;

import com.rtms.entity.enums.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Club Manager ghi nhận tiền chủ ngựa trả (tiền mặt hoặc chuyển khoản). */
public record RecordPaymentRequest(
        @NotNull(message = "Vui lòng nhập số tiền.") @Positive(message = "Số tiền phải lớn hơn 0.") BigDecimal amount,
        @NotNull(message = "Vui lòng chọn cách trả.") PaymentMethod method,
        @Size(max = 100, message = "Mã tham chiếu tối đa 100 ký tự.") String reference
) {}
