package com.rtms.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Club Manager chỉnh giá gói mỗi tháng (VND), số buổi tập tối đa của Gói cơ bản và hạn thanh toán tháng đầu. */
public record UpdatePackageSettingsRequest(
        @NotNull(message = "Nhập giá Gói cơ bản.") @Min(value = 2_000, message = "Giá gói tối thiểu 2.000đ (giới hạn của PayOS).")
        @Max(value = 1_000_000_000, message = "Giá gói quá lớn.") Integer basicMonthlyFee,
        @NotNull(message = "Nhập giá Gói nâng cao.") @Min(value = 2_000, message = "Giá gói tối thiểu 2.000đ (giới hạn của PayOS).")
        @Max(value = 1_000_000_000, message = "Giá gói quá lớn.") Integer advancedMonthlyFee,
        @NotNull(message = "Nhập số buổi tập mỗi tuần của Gói cơ bản.") @Min(value = 1, message = "Ít nhất 1 buổi mỗi tuần.")
        @Max(value = 14, message = "Tối đa 14 buổi mỗi tuần.") Integer basicMaxSessionsPerWeek,
        @NotNull(message = "Nhập số ngày được thanh toán.") @Min(value = 1, message = "Ít nhất 1 ngày.")
        @Max(value = 30, message = "Tối đa 30 ngày.") Integer paymentDueDays
) {}
