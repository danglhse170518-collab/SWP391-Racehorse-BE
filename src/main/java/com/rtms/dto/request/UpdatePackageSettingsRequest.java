package com.rtms.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Club Manager chỉnh giá gói mỗi tháng (VND), số buổi tập/tuần và số giải/tháng của Gói cơ bản, hạn thanh toán tháng đầu. */
public record UpdatePackageSettingsRequest(
        @NotNull(message = "Nhập giá Gói cơ bản.") @Min(value = 2_000, message = "Giá gói tối thiểu 2.000đ (giới hạn của PayOS).")
        @Max(value = 1_000_000_000, message = "Giá gói quá lớn.") Integer basicMonthlyFee,
        @NotNull(message = "Nhập giá Gói nâng cao.") @Min(value = 2_000, message = "Giá gói tối thiểu 2.000đ (giới hạn của PayOS).")
        @Max(value = 1_000_000_000, message = "Giá gói quá lớn.") Integer advancedMonthlyFee,
        @NotNull(message = "Nhập số buổi tập mỗi tuần của Gói cơ bản.") @Min(value = 1, message = "Ít nhất 1 buổi mỗi tuần.")
        @Max(value = 14, message = "Tối đa 14 buổi mỗi tuần.") Integer basicMaxSessionsPerWeek,
        @NotNull(message = "Nhập số ngày được thanh toán.") @Min(value = 1, message = "Ít nhất 1 ngày.")
        @Max(value = 30, message = "Tối đa 30 ngày.") Integer paymentDueDays,
        /** Không gửi: giữ số hiện tại. */
        @Min(value = 1, message = "Ít nhất 1 giải mỗi tháng.") @Max(value = 31, message = "Tối đa 31 giải mỗi tháng.")
        Integer basicMaxRacesPerMonth,
        /** Không gửi: giữ số hiện tại. */
        @Min(value = 7, message = "Gói cơ bản khám định kỳ cách nhau ít nhất 7 ngày.") @Max(value = 90, message = "Tối đa 90 ngày.")
        Integer basicRoutineExamGapDays
) {
    public UpdatePackageSettingsRequest(Integer basicMonthlyFee, Integer advancedMonthlyFee, Integer basicMaxSessionsPerWeek,
                                        Integer paymentDueDays) {
        this(basicMonthlyFee, advancedMonthlyFee, basicMaxSessionsPerWeek, paymentDueDays, null, null);
    }

    public UpdatePackageSettingsRequest(Integer basicMonthlyFee, Integer advancedMonthlyFee, Integer basicMaxSessionsPerWeek,
                                        Integer paymentDueDays, Integer basicMaxRacesPerMonth) {
        this(basicMonthlyFee, advancedMonthlyFee, basicMaxSessionsPerWeek, paymentDueDays, basicMaxRacesPerMonth, null);
    }
}
