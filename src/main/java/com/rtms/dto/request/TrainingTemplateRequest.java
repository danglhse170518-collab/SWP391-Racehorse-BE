package com.rtms.dto.request;

import com.rtms.entity.enums.ServicePackage;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Head Trainer tạo hoặc sửa giáo án mẫu. Không còn nhận {@code phase} (giai đoạn cũ của mẫu được giữ nguyên).
 * {@code servicePackage} bắt buộc khi tạo; khi sửa, bỏ trống nghĩa là giữ gói hiện có (mẫu cũ chưa có gói vẫn chưa có).
 * {@code recovery} bỏ trống = không phải mẫu hồi phục. {@code version} bắt buộc khi sửa (PUT), bỏ qua khi tạo.
 */
public record TrainingTemplateRequest(
        ServicePackage servicePackage,
        Boolean recovery,
        @NotBlank(message = "Vui lòng nhập tên giáo án mẫu.")
        @Size(max = 100, message = "Tên tối đa 100 ký tự.") String name,
        @NotNull(message = "Vui lòng nhập tuổi tối thiểu.")
        @Min(value = 0, message = "Tuổi tối thiểu từ 0 đến 30.") @Max(value = 30, message = "Tuổi tối thiểu từ 0 đến 30.") Integer minAgeYears,
        @NotNull(message = "Vui lòng nhập số buổi mỗi tuần.")
        @Min(value = 1, message = "Số buổi mỗi tuần từ 1 đến 14.") @Max(value = 14, message = "Số buổi mỗi tuần từ 1 đến 14.") Integer sessionsPerWeek,
        @NotNull(message = "Vui lòng nhập cự ly tối thiểu.")
        @Min(value = 200, message = "Cự ly từ 200 đến 5000 m.") @Max(value = 5000, message = "Cự ly từ 200 đến 5000 m.") Integer minDistanceM,
        @NotNull(message = "Vui lòng nhập cự ly tối đa.")
        @Min(value = 200, message = "Cự ly từ 200 đến 5000 m.") @Max(value = 5000, message = "Cự ly từ 200 đến 5000 m.") Integer maxDistanceM,
        @NotNull(message = "Vui lòng nhập tỷ lệ buổi Nhẹ.")
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer lightPct,
        @NotNull(message = "Vui lòng nhập tỷ lệ buổi Vừa.")
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer mediumPct,
        @NotNull(message = "Vui lòng nhập tỷ lệ buổi Nặng.")
        @Min(value = 0, message = "Tỷ lệ từ 0 đến 100.") @Max(value = 100, message = "Tỷ lệ từ 0 đến 100.") Integer heavyPct,
        Long version
) {

    @AssertTrue(message = "Cự ly tối thiểu không được lớn hơn cự ly tối đa.")
    public boolean isDistanceRangeValid() {
        return minDistanceM == null || maxDistanceM == null || minDistanceM <= maxDistanceM;
    }

    @AssertTrue(message = "Tổng tỷ lệ Nhẹ, Vừa, Nặng phải bằng 100%.")
    public boolean isPercentSumValid() {
        return lightPct == null || mediumPct == null || heavyPct == null || lightPct + mediumPct + heavyPct == 100;
    }
}
